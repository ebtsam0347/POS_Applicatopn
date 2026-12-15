package com.pos.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import com.pos.inventory.service.StockService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class InventoryIntegrationTest extends IntegrationTestBase {

    @Autowired StockService stock;
    @Autowired TransactionTemplate tx;

    private long main() {
        return jdbc.queryForObject("select id from core.branches where code = 'MAIN'", Long.class);
    }

    /** New product with one variant; returns {variantId, barcode}. */
    private Object[] newItem(String admin) throws Exception {
        String article = "INV" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult r = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Scuba Trouser\",\"price\":3500}"))
                .andExpect(status().isCreated()).andReturn();
        Integer id = JsonPath.read(body(r), "$.variants[0].id");
        String barcode = JsonPath.read(body(r), "$.variants[0].barcode");
        return new Object[]{id.longValue(), barcode};
    }

    private long newSupplier(String admin) throws Exception {
        MvcResult r = mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("name", "Al-Noor Textiles " + SEQ.incrementAndGet() + System.nanoTime())))
                .andExpect(status().isCreated()).andReturn();
        return ((Integer) JsonPath.read(body(r), "$.id")).longValue();
    }

    private ResultActions receive(String admin, long supplier, long variant, int qty, String cost) throws Exception {
        return mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":" + qty + ",\"unitCost\":" + cost + "}]}"));
    }

    private int qty(long variant) {
        return stock.peek(main(), variant).qty();
    }

    private BigDecimal supplierOwed(long supplier) {
        return jdbc.queryForObject("""
                select coalesce(sum(l.credit) - sum(l.debit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_PAYABLE'
                where l.party_type = 'SUPPLIER' and l.party_id = ?""", BigDecimal.class, supplier);
    }

    /** The Inventory account must always equal the stock valued at average cost. */
    @AfterEach
    void inventoryAccountMatchesStockValue() {
        BigDecimal account = jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'INVENTORY'""", BigDecimal.class);
        BigDecimal movements = jdbc.queryForObject("select coalesce(sum(value), 0) from inventory.stock_movements",
                BigDecimal.class);
        assertThat(account).isEqualByComparingTo(movements);
    }

    @Test
    void purchasesAddStockAverageTheCostAndAreOwedToTheSupplier() throws Exception {
        String admin = adminToken();
        long variant = (long) newItem(admin)[0];
        long supplier = newSupplier(admin);

        receive(admin, supplier, variant, 10, "1000").andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value(org.hamcrest.Matchers.startsWith("MAIN-GRN-")))
                .andExpect(jsonPath("$.total").value(10000.0));
        receive(admin, supplier, variant, 10, "1200").andExpect(status().isCreated());

        StockService.Level level = stock.peek(main(), variant);
        assertThat(level.qty()).isEqualTo(20);
        assertThat(level.avgCost()).isEqualByComparingTo("1100");
        assertThat(supplierOwed(supplier)).isEqualByComparingTo("22000");
    }

    @Test
    void stockCannotGoBelowZero() throws Exception {
        String admin = adminToken();
        long variant = (long) newItem(admin)[0];
        receive(admin, newSupplier(admin), variant, 2, "900").andExpect(status().isCreated());
        mvc.perform(post("/inventory/adjustments").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"DAMAGE\",\"date\":\"" + LocalDate.now() + "\",\"reason\":\"torn\","
                                + "\"lines\":[{\"variantId\":" + variant + ",\"qty\":-3}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(qty(variant)).isEqualTo(2);
    }

    @Test
    void damagePostsAShortageAtAverageCost() throws Exception {
        String admin = adminToken();
        long variant = (long) newItem(admin)[0];
        receive(admin, newSupplier(admin), variant, 5, "800").andExpect(status().isCreated());
        mvc.perform(post("/inventory/adjustments").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"DAMAGE\",\"date\":\"" + LocalDate.now() + "\",\"reason\":\"stained\","
                                + "\"lines\":[{\"variantId\":" + variant + ",\"qty\":-2}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value(-1600.0));
        assertThat(qty(variant)).isEqualTo(3);
    }

    @Test
    void paymentAndReturnReduceWhatWeOwe() throws Exception {
        String admin = adminToken();
        long variant = (long) newItem(admin)[0];
        long supplier = newSupplier(admin);
        receive(admin, supplier, variant, 10, "500").andExpect(status().isCreated());
        long cash = jdbc.queryForObject("select id from accounting.accounts where system_key = 'CASH'", Long.class);

        mvc.perform(post("/inventory/supplier-payments").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now()
                                + "\",\"amount\":3000,\"paidFromAccountId\":" + cash + "}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/inventory/purchase-returns").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now()
                                + "\",\"reason\":\"faulty zips\",\"lines\":[{\"variantId\":" + variant + ",\"qty\":2}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value(1000.0));

        assertThat(supplierOwed(supplier)).isEqualByComparingTo("1000"); // 5000 − 3000 − 1000
        assertThat(qty(variant)).isEqualTo(8);
        mvc.perform(get("/suppliers/" + supplier + "/statement").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.closing").value(1000.0));
    }

    @Test
    void countApprovalBooksTheDifference() throws Exception {
        String admin = adminToken();
        Object[] item = newItem(admin);
        long variant = (long) item[0];
        receive(admin, newSupplier(admin), variant, 5, "700").andExpect(status().isCreated());

        MvcResult started = mvc.perform(post("/inventory/counts").header("Authorization", "Bearer " + admin))
                .andExpect(status().isCreated()).andReturn();
        Integer countId = JsonPath.read(body(started), "$.id");
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/inventory/counts/" + countId + "/scan").header("Authorization", "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON).content(json("code", (String) item[1])))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/inventory/counts/" + countId).header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.lines[0].countedQty").value(3))
                .andExpect(jsonPath("$.lines[0].difference").value(-2));
        mvc.perform(post("/inventory/counts/" + countId + "/approve").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(qty(variant)).isEqualTo(3);
    }

    @Test
    void twoTillsCannotBothTakeTheLastPiece() throws Exception {
        String admin = adminToken();
        long variant = (long) newItem(admin)[0];
        receive(admin, newSupplier(admin), variant, 1, "1000").andExpect(status().isCreated());
        long branch = main();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = List.of(1, 2).stream().map(n -> pool.submit(() -> {
            go.await();
            try {
                tx.executeWithoutResult(s -> stock.apply(branch, List.of(new StockService.Change(variant, -1, null)),
                        "ADJUSTMENT", "TEST", 900000L + n, "TEST-" + n));
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        })).toList();
        go.countDown();
        int ok = 0;
        for (Future<Boolean> f : results) ok += f.get(30, TimeUnit.SECONDS) ? 1 : 0;
        pool.shutdown();

        assertThat(ok).isEqualTo(1);
        assertThat(qty(variant)).isZero();
        // test-only movements bypassed the journal: put the piece back the same way so the
        // inventory-account check after this test still holds
        tx.executeWithoutResult(s -> stock.apply(branch, List.of(new StockService.Change(variant, 1, null)),
                "ADJUSTMENT", "TEST", 900003L, "TEST-3"));
    }
}
