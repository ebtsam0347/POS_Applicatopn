package com.pos.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class TransferIntegrationTest extends IntegrationTestBase {

    /** A second branch; named to sort after "Main Branch" so other tests still sign in at Main. */
    private long newBranch(String admin) throws Exception {
        String code = "Z" + (SEQ.incrementAndGet() % 1000) + (System.nanoTime() % 1000);
        MvcResult r = mvc.perform(post("/branches").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Zz Branch " + code + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(body(r), "$.id")).longValue();
    }

    private long item(String admin) throws Exception {
        String article = "TRF" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Shalwar Suit\",\"price\":4000}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Number) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        long supplier = ((Number) JsonPath.read(body(mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json("name", "Transfer Supplier " + System.nanoTime())))
                .andReturn()), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":10,\"unitCost\":1500}]}")).andExpect(status().isCreated());
        return variant;
    }

    private int qty(long branch, long variant) {
        Integer q = jdbc.queryForObject("select coalesce(sum(qty), 0) from inventory.stock_levels where branch_id = ? and variant_id = ?",
                Integer.class, branch, variant);
        return q == null ? 0 : q;
    }

    private BigDecimal balance(String key) {
        return jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id where a.system_key = ?""", BigDecimal.class, key);
    }

    private String switchTo(String token, long branch) throws Exception {
        MvcResult r = mvc.perform(post("/auth/branch").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"branchId\":" + branch + "}"))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(body(r), "$.accessToken");
    }

    @AfterEach
    void inventoryStillMatchesStock() {
        BigDecimal inventory = balance("INVENTORY");
        BigDecimal stockValue = jdbc.queryForObject("select coalesce(sum(value), 0) from inventory.stock_movements", BigDecimal.class);
        assertThat(inventory).isEqualByComparingTo(stockValue);
    }

    @Test
    void sendThenReceiveWithOneShortThenCancelAnother() throws Exception {
        String admin = adminToken();
        long main = jdbc.queryForObject("select id from core.branches where code = 'MAIN'", Long.class);
        long other = newBranch(admin);
        long v = item(admin);
        BigDecimal transitBefore = balance("INVENTORY_TRANSIT");
        BigDecimal shortBefore = balance("STOCK_SHORTAGE");

        // Main sends 4 at 1500 each: 6000 on the way
        String sent = body(mvc.perform(post("/inventory/transfers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toBranchId\":" + other + ",\"lines\":[{\"variantId\":" + v + ",\"qty\":4}],\"note\":\"Eid stock\"}"))
                .andExpect(status().isCreated()).andReturn());
        long id = ((Number) JsonPath.read(sent, "$.id")).longValue();
        assertThat(JsonPath.<String>read(sent, "$.transferNo")).contains("-TRF-");
        assertThat(qty(main, v)).isEqualTo(6);
        assertThat(balance("INVENTORY_TRANSIT").subtract(transitBefore)).isEqualByComparingTo("6000");

        // Main can't receive its own transfer
        mvc.perform(post("/inventory/transfers/" + id + "/receive").header("Authorization", "Bearer " + admin))
                .andExpect(status().isForbidden());

        // At the other branch, 3 of the 4 arrived: 4500 in stock, 1500 written off
        String there = switchTo(admin, other);
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + there))
                .andExpect(status().isOk()).andExpect(jsonPath("$.branch.id").value((int) other));
        long lineId = ((Number) JsonPath.read(sent, "$.lines[0].id")).longValue();
        mvc.perform(post("/inventory/transfers/" + id + "/receive").header("Authorization", "Bearer " + there)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"lineId\":" + lineId + ",\"qtyReceived\":3}],\"note\":\"One missing\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"));
        assertThat(qty(other, v)).isEqualTo(3);
        assertThat(balance("INVENTORY_TRANSIT")).isEqualByComparingTo(transitBefore);
        assertThat(balance("STOCK_SHORTAGE").subtract(shortBefore)).isEqualByComparingTo("1500");

        // Received twice is refused
        mvc.perform(post("/inventory/transfers/" + id + "/receive").header("Authorization", "Bearer " + there))
                .andExpect(status().isConflict());

        // Main sends 2 more, then cancels: stock back at Main
        String again = adminToken();
        long second = ((Number) JsonPath.read(body(mvc.perform(post("/inventory/transfers").header("Authorization", "Bearer " + again)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"toBranchId\":" + other + ",\"lines\":[{\"variantId\":" + v + ",\"qty\":2}]}"))
                .andExpect(status().isCreated()).andReturn()), "$.id")).longValue();
        assertThat(qty(main, v)).isEqualTo(4);
        mvc.perform(post("/inventory/transfers/" + second + "/cancel").header("Authorization", "Bearer " + again)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Wrong branch\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(qty(main, v)).isEqualTo(6);
        assertThat(balance("INVENTORY_TRANSIT")).isEqualByComparingTo(transitBefore);

        // The other branch sees the first one as incoming
        String incoming = body(mvc.perform(get("/inventory/transfers").param("direction", "IN")
                .header("Authorization", "Bearer " + there)).andExpect(status().isOk()).andReturn());
        assertThat(incoming).contains(JsonPath.<String>read(sent, "$.transferNo"));
    }

    @Test
    void aCashierCannotSwitchToABranchTheyAreNotIn() throws Exception {
        long other = newBranch(adminToken());
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/auth/branch").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"branchId\":" + other + "}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/inventory/transfers").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                .content("{\"toBranchId\":" + other + ",\"lines\":[{\"variantId\":1,\"qty\":1}]}"))
                .andExpect(status().isForbidden());
    }
}
