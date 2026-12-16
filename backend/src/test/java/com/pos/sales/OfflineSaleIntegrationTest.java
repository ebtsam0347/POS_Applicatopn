package com.pos.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class OfflineSaleIntegrationTest extends IntegrationTestBase {

    private long oneInStock(String admin) throws Exception {
        String article = "OFF" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Dupatta\",\"price\":1500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Number) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        long supplier = ((Number) JsonPath.read(body(mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json("name", "Offline Supplier " + System.nanoTime())))
                .andReturn()), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":1,\"unitCost\":700}]}")).andExpect(status().isCreated());
        return variant;
    }

    private static String sale(String key, long variant, int qty, String method, LocalDateTime at) {
        return "{\"idempotencyKey\":\"" + key + "\",\"lines\":[{\"variantId\":" + variant + ",\"qty\":" + qty + "}],"
                + "\"payments\":[{\"methodCode\":\"" + method + "\",\"amount\":" + (qty * 1500) + "}],"
                + "\"offlineAt\":\"" + at.truncatedTo(ChronoUnit.SECONDS) + "\",\"offlineRef\":\"OFF-1-0001\"}";
    }

    @Test
    void anOfflineSaleGoesInAsItHappenedOnceEvenIfStockIsShort() throws Exception {
        String admin = adminToken();
        long variant = oneInStock(admin);
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":0}")).andExpect(status().isCreated());

        // The till sold 2 while offline although the system shows 1
        LocalDateTime at = LocalDateTime.now().minusHours(2);
        String key = UUID.randomUUID().toString();
        String first = body(mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content(sale(key, variant, 2, "CASH", at)))
                .andExpect(status().isCreated()).andReturn());
        assertThat(JsonPath.<String>read(first, "$.soldAt")).startsWith(at.truncatedTo(ChronoUnit.MINUTES).toString().substring(0, 16));
        assertThat(JsonPath.<String>read(first, "$.notes")).contains("OFF-1-0001");
        assertThat(jdbc.queryForObject("select qty from inventory.stock_levels where variant_id = ?", Integer.class, variant)).isEqualTo(-1);

        // Sent again after a lost answer: the same bill, not a second one
        String again = body(mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content(sale(key, variant, 2, "CASH", at)))
                .andReturn());
        assertThat(JsonPath.<Integer>read(again, "$.id")).isEqualTo(JsonPath.<Integer>read(first, "$.id"));

        // Credit notes and on-account need the server, and a week is the limit
        mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                .content(sale(UUID.randomUUID().toString(), variant, 1, "STORE_CREDIT", at)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OFFLINE_PAYMENT"));
        mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                .content(sale(UUID.randomUUID().toString(), variant, 1, "CASH", LocalDateTime.now().minusDays(8))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OFFLINE_TOO_OLD"));

        // The till's own copy of the catalog has the item
        String catalog = body(mvc.perform(get("/sales/till/catalog").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andReturn());
        assertThat(catalog).contains("\"variantId\":" + variant);

        // Quick picks: something has sold today, so the list isn't empty and each carries its shelf stock
        String quick = body(mvc.perform(get("/sales/till/quick-items").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].item.variantId").isNumber())
                .andExpect(jsonPath("$[0].stock").isNumber()).andExpect(jsonPath("$[0].variants").isNumber()).andReturn());
        // The size/colour picker lists every variant of that product with its stock
        Integer product = JsonPath.read(quick, "$[0].item.productId");
        mvc.perform(get("/sales/till/products/" + product + "/variants").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].item.productId").value(product))
                .andExpect(jsonPath("$[0].stock").isNumber());
        mvc.perform(get("/sales/till/categories").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        // A category tab: one tile per product of that category (the SQL runs even when it is empty)
        mvc.perform(get("/sales/till/quick-items?category=1").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
    }
}
