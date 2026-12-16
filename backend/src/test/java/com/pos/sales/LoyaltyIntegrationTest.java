package com.pos.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class LoyaltyIntegrationTest extends IntegrationTestBase {

    @BeforeEach
    void loyaltyOn() throws Exception {
        mvc.perform(put("/settings").header("Authorization", "Bearer " + adminToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loyalty.enabled\":\"true\",\"loyalty.points-per-100\":\"1\",\"loyalty.point-value\":\"1\","
                        + "\"loyalty.min-redeem\":\"10\"}"))
                .andExpect(status().isOk());
    }

    @AfterEach
    void loyaltyOff() throws Exception {
        mvc.perform(put("/settings").header("Authorization", "Bearer " + adminToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loyalty.enabled\":\"false\"}")).andExpect(status().isOk());
    }

    private long stockedItem(String admin) throws Exception {
        String article = "LOY" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Kurta\",\"price\":2500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Number) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        long supplier = ((Number) JsonPath.read(body(mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json("name", "Loyalty Supplier " + System.nanoTime())))
                .andReturn()), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":20,\"unitCost\":1200}]}")).andExpect(status().isCreated());
        return variant;
    }

    private long customer(String admin) throws Exception {
        MvcResult c = mvc.perform(post("/customers").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bilal\",\"phone\":\"0333" + (1000000 + SEQ.incrementAndGet()) + "\",\"creditLimit\":0}"))
                .andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(body(c), "$.id")).longValue();
    }

    private ResultActions sell(String user, long customer, long item, int qty, int pay, Integer redeem) throws Exception {
        return mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + user).contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"customerId\":" + customer
                        + ",\"lines\":[{\"variantId\":" + item + ",\"qty\":" + qty + "}],"
                        + (redeem == null ? "" : "\"redeemPoints\":" + redeem + ",")
                        + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":" + pay + "}]}"));
    }

    private int points(String admin, long customer) throws Exception {
        String a = body(mvc.perform(get("/sales/customers/" + customer + "/loyalty").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        return JsonPath.read(a, "$.balance");
    }

    @Test
    void earnSpendReturnAndVoid() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        long cust = customer(admin);
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":0}")).andExpect(status().isCreated());

        // 5000 earns 50 points
        String first = body(sell(cashier, cust, item, 2, 5000, null).andExpect(status().isCreated()).andReturn());
        assertThat(JsonPath.<Integer>read(first, "$.loyalty.earned")).isEqualTo(50);
        assertThat(points(admin, cust)).isEqualTo(50);

        // Spend 20 points on a 2500 bill: pays 2480 and earns 24
        String second = body(sell(cashier, cust, item, 1, 2480, 20).andExpect(status().isCreated()).andReturn());
        assertThat(JsonPath.read(second, "$.total").toString()).startsWith("2480");
        assertThat(JsonPath.<Integer>read(second, "$.loyalty.redeemed")).isEqualTo(20);
        assertThat(points(admin, cust)).isEqualTo(54);

        // Can't spend more than there is, or less than the minimum
        sell(cashier, cust, item, 1, 2500, 500).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LOYALTY_BALANCE"));
        sell(cashier, cust, item, 1, 2500, 5).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LOYALTY_MIN"));

        // Return half of the first bill: half its 50 points go back
        mvc.perform(post("/sales/returns").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"invoiceId\":" + JsonPath.read(first, "$.id")
                        + ",\"lines\":[{\"invoiceLineId\":" + JsonPath.read(first, "$.lines[0].id") + ",\"qty\":1}],"
                        + "\"refundMethod\":\"STORE_CREDIT\",\"reason\":\"Size\"}"))
                .andExpect(status().isCreated());
        assertThat(points(admin, cust)).isEqualTo(29);

        // Void the second bill: its 24 earned go, its 20 spent come back
        mvc.perform(post("/sales/invoices/" + JsonPath.read(second, "$.id") + "/void").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Wrong customer\"}")).andExpect(status().isOk());
        assertThat(points(admin, cust)).isEqualTo(25);
    }

    @Test
    void pointsDoNotCountAgainstTheCashierDiscountLimit() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        long cust = customer(admin);
        mvc.perform(post("/sales/customers/" + cust + "/loyalty").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"points\":400,\"note\":\"Welcome gift\"}"))
                .andExpect(status().isOk());
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":0}")).andExpect(status().isCreated());
        // 300 off a 2500 bill is 12%, above the 10% cashier limit, but it is the customer's own points
        sell(cashier, cust, item, 1, 2200, 300).andExpect(status().isCreated());
        // A cashier can't hand out points
        mvc.perform(post("/sales/customers/" + cust + "/loyalty").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"points\":100,\"note\":\"x\"}"))
                .andExpect(status().isForbidden());
    }
}
