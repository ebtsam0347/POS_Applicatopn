package com.pos.online;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import com.pos.online.shopify.ShopifyGateway;
import com.pos.online.shopify.ShopifyGateway.Line;
import com.pos.online.shopify.ShopifyGateway.Order;
import com.pos.online.shopify.ShopifyGateway.OrdersPage;
import com.pos.online.shopify.ShopifyGateway.StockQty;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

class OnlineSyncIntegrationTest extends IntegrationTestBase {

    static final String LOCATION = "gid://shopify/Location/111";

    @MockitoBean ShopifyGateway shopify;

    /** What the fake Shopify answers to the next order pull. */
    final List<Order> orders = new CopyOnWriteArrayList<>();
    /** Every stock figure the POS sent. */
    final List<StockQty> sent = new CopyOnWriteArrayList<>();

    @BeforeEach
    void fakeShopify() throws Exception {
        when(shopify.configured()).thenReturn(true);
        when(shopify.locations()).thenReturn(List.of(new ShopifyGateway.Location(LOCATION, "Shop", true)));
        when(shopify.inventoryItemIds(anyCollection())).thenAnswer(inv -> {
            Map<String, String> m = new java.util.HashMap<>();
            for (Object v : (java.util.Collection<?>) inv.getArgument(0)) m.put((String) v, v + "-item");
            return m;
        });
        when(shopify.setAvailable(anyString(), anyList())).thenAnswer(inv -> {
            sent.addAll(inv.getArgument(1));
            return List.of();
        });
        when(shopify.ordersUpdatedSince(any(), any())).thenAnswer(inv -> new OrdersPage(new ArrayList<>(orders), null));

        mvc.perform(put("/online/sync/settings").header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"locationId\":\"" + LOCATION + "\"}"))
                .andExpect(status().isOk());
    }

    /** A product linked to Shopify with 10 pieces bought at 1200; returns [variant id, shopify variant gid]. */
    private Object[] linkedItem(String admin) throws Exception {
        String article = "WEB" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Web Polo\",\"price\":2500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Number) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        String gid = "gid://shopify/ProductVariant/" + System.nanoTime();
        jdbc.update("update catalog.variants set shopify_variant_id = ? where id = ?", gid, variant);
        long supplier = ((Number) JsonPath.read(body(mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json("name", "Web Supplier " + System.nanoTime())))
                .andReturn()), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":10,\"unitCost\":1200}]}")).andExpect(status().isCreated());
        return new Object[] {variant, gid};
    }

    private static Order order(String id, String name, String variantGid, int qty, boolean fulfilled, Instant fulfilledAt,
            Instant cancelledAt, boolean refunded) {
        Instant now = Instant.now();
        return new Order(id, name, now.minus(1, ChronoUnit.HOURS), now, cancelledAt, fulfilled, fulfilledAt, refunded,
                refunded ? "REFUNDED" : "PENDING", fulfilled ? "FULFILLED" : "UNFULFILLED", true, "Cash on Delivery (COD)",
                "Ali Raza", "03001234567", "Lahore", "House 1, Block N", new BigDecimal("4500"), new BigDecimal("500"),
                new BigDecimal("200"), new BigDecimal("4700"),
                List.of(new Line(id + "-L1", variantGid, null, "Web Polo - M", qty, new BigDecimal("2500"), new BigDecimal("500"))));
    }

    private void pull(String admin) throws Exception {
        mvc.perform(post("/online/sync/orders").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
    }

    private int lastSent(String gid) {
        String item = gid + "-item";
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i).inventoryItemId().equals(item)) return sent.get(i).quantity();
        }
        return -1;
    }

    private int shelf(long variant) {
        return jdbc.queryForObject("select qty from inventory.stock_levels where variant_id = ?", Integer.class, variant);
    }

    private BigDecimal codReceivable() {
        return jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id where a.system_key = 'COD_RECEIVABLE'""", BigDecimal.class);
    }

    private String orderStatus(String shopifyId) {
        return jdbc.queryForObject("select status from online.orders where shopify_order_id = ?", String.class, shopifyId);
    }

    @Test
    void openOrderReservesThenDeliveryIsASaleAndARefusedParcelComesBack() throws Exception {
        String admin = adminToken();
        Object[] item = linkedItem(admin);
        long variant = (Long) item[0];
        String gid = (String) item[1];

        mvc.perform(post("/online/sync/stock").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        assertThat(lastSent(gid)).isEqualTo(10);

        // New order for 2: reserved, so Shopify now shows 8 while the shelf still has 10
        String id = "gid://shopify/Order/" + System.nanoTime();
        orders.clear();
        orders.add(order(id, "#" + SEQ.incrementAndGet(), gid, 2, false, null, null, false));
        pull(admin);
        assertThat(orderStatus(id)).isEqualTo("OPEN");
        mvc.perform(post("/online/sync/stock").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        assertThat(lastSent(gid)).isEqualTo(8);
        assertThat(shelf(variant)).isEqualTo(10);

        // Delivered: a sale of 4700 on COD receivable, stock 8
        BigDecimal codBefore = codReceivable();
        orders.clear();
        orders.add(order(id, "#x", gid, 2, true, Instant.now(), null, false));
        pull(admin);
        assertThat(orderStatus(id)).isEqualTo("FULFILLED");
        assertThat(shelf(variant)).isEqualTo(8);
        assertThat(codReceivable().subtract(codBefore)).isEqualByComparingTo("4700");
        String saleNo = jdbc.queryForObject("select sale_no from online.orders where shopify_order_id = ?", String.class, id);
        assertThat(saleNo).contains("-WEB-");

        // The same answer again changes nothing (no second sale)
        pull(admin);
        assertThat(shelf(variant)).isEqualTo(8);
        assertThat(jdbc.queryForObject("select count(*) from online.orders where shopify_order_id = ?", Integer.class, id)).isEqualTo(1);

        // Refused at the door and cancelled in Shopify: stock back, receivable cleared
        orders.clear();
        orders.add(order(id, "#x", gid, 2, true, Instant.now(), Instant.now(), false));
        pull(admin);
        assertThat(orderStatus(id)).isEqualTo("RETURNED");
        assertThat(shelf(variant)).isEqualTo(10);
        assertThat(codReceivable()).isEqualByComparingTo(codBefore);

        // Books still balance
        mvc.perform(get("/reports/balance-sheet").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.balanced").value(true));
    }

    @Test
    void cancelledBeforeDeliveryJustFreesTheReservation() throws Exception {
        String admin = adminToken();
        Object[] item = linkedItem(admin);
        String gid = (String) item[1];
        String id = "gid://shopify/Order/" + System.nanoTime();
        orders.clear();
        orders.add(order(id, "#c" + SEQ.incrementAndGet(), gid, 3, false, null, null, false));
        pull(admin);
        orders.clear();
        orders.add(order(id, "#c", gid, 3, false, null, Instant.now(), false));
        pull(admin);
        assertThat(orderStatus(id)).isEqualTo("CANCELLED");
        assertThat(shelf((Long) item[0])).isEqualTo(10);
        mvc.perform(post("/online/sync/stock").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        assertThat(lastSent(gid)).isEqualTo(10);
    }

    @Test
    void ordersDeliveredBeforeTheSyncStartedAreLeftAlone() throws Exception {
        String admin = adminToken();
        Object[] item = linkedItem(admin);
        String id = "gid://shopify/Order/" + System.nanoTime();
        orders.clear();
        orders.add(order(id, "#old", (String) item[1], 1, true, Instant.parse("2020-01-01T10:00:00Z"), null, false));
        pull(admin);
        assertThat(jdbc.queryForObject("select count(*) from online.orders where shopify_order_id = ?", Integer.class, id)).isZero();
        assertThat(shelf((Long) item[0])).isEqualTo(10);
    }

    @Test
    void unknownItemIsFlaggedAndListsShowIt() throws Exception {
        String admin = adminToken();
        String id = "gid://shopify/Order/" + System.nanoTime();
        orders.clear();
        orders.add(order(id, "#u" + SEQ.incrementAndGet(), "gid://shopify/ProductVariant/does-not-exist", 1, false, null, null, false));
        pull(admin);
        String page = body(mvc.perform(get("/online/orders").param("status", "ATTENTION")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isOk()).andReturn());
        List<String> attention = JsonPath.read(page, "$.items[*].attention");
        assertThat(attention).anyMatch(a -> a.startsWith("Not in the POS catalog"));
        mvc.perform(get("/online/sync").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void cashierCannotRunTheSync() throws Exception {
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/online/sync/orders").header("Authorization", "Bearer " + cashier)).andExpect(status().isForbidden());
        mvc.perform(get("/online/orders").header("Authorization", "Bearer " + cashier)).andExpect(status().isForbidden());
    }
}
