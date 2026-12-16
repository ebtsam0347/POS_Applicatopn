package com.pos.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class ReportsIntegrationTest extends IntegrationTestBase {

    private static BigDecimal dec(String json, String path) {
        return new BigDecimal(JsonPath.read(json, path).toString());
    }

    private String salesReport(String token) throws Exception {
        String today = LocalDate.now().toString();
        return body(mvc.perform(get("/reports/sales").param("from", today).param("to", today)
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn());
    }

    private String pnl(String token) throws Exception {
        String today = LocalDate.now().toString();
        return body(mvc.perform(get("/reports/profit-and-loss").param("from", today).param("to", today)
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn());
    }

    private static BigDecimal result(String statement, String name) {
        java.util.List<Object> v = JsonPath.read(statement, "$.results[?(@.name == '" + name + "')].amount");
        return new BigDecimal(v.get(0).toString());
    }

    @Test
    void salesReportAndProfitAndLossAgreeWithWhatWasSold() throws Exception {
        String admin = adminToken();
        String before = salesReport(admin);
        String pnlBefore = pnl(admin);

        // Product priced 2500, bought at 1200
        String article = "RPT" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Report Tee\",\"price\":2500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Integer) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        long supplier = ((Integer) JsonPath.read(body(mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json("name", "Report Supplier " + System.nanoTime())))
                .andReturn()), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                        + variant + ",\"qty\":10,\"unitCost\":1200}]}")).andExpect(status().isCreated());

        // Cashier sells 2 with 10% off (4500), then takes 1 back as a credit note (2250)
        String cashier = readyUser("CASHIER");
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":0}")).andExpect(status().isCreated());
        String bill = body(mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"lines\":[{\"variantId\":" + variant + ",\"qty\":2}],"
                        + "\"billDiscountPercent\":10,\"payments\":[{\"methodCode\":\"CASH\",\"amount\":4500}]}"))
                .andExpect(status().isCreated()).andReturn());
        mvc.perform(post("/sales/returns").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"invoiceId\":" + JsonPath.read(bill, "$.id")
                        + ",\"lines\":[{\"invoiceLineId\":" + JsonPath.read(bill, "$.lines[0].id") + ",\"qty\":1}],"
                        + "\"refundMethod\":\"STORE_CREDIT\",\"reason\":\"Too small\"}"))
                .andExpect(status().isCreated());

        String after = salesReport(admin);
        // net 4500 − 2250 = 2250; cost 2400 − 1200 = 1200; profit 1050
        assertThat(dec(after, "$.totals.bills").subtract(dec(before, "$.totals.bills"))).isEqualByComparingTo("1");
        assertThat(dec(after, "$.totals.netSales").subtract(dec(before, "$.totals.netSales"))).isEqualByComparingTo("2250");
        assertThat(dec(after, "$.totals.cost").subtract(dec(before, "$.totals.cost"))).isEqualByComparingTo("1200");
        assertThat(dec(after, "$.totals.grossProfit").subtract(dec(before, "$.totals.grossProfit"))).isEqualByComparingTo("1050");
        assertThat(dec(after, "$.totals.returnsTotal").subtract(dec(before, "$.totals.returnsTotal"))).isEqualByComparingTo("2250");
        assertThat(JsonPath.<Integer>read(after, "$.daily.length()")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(after, "$.byHour.length()")).isEqualTo(24);
        assertThat(after).contains("Report Tee");

        // Profit and loss from the journal moves by the same amounts
        String pnlAfter = pnl(admin);
        assertThat(result(pnlAfter, "Net sales").subtract(result(pnlBefore, "Net sales"))).isEqualByComparingTo("2250");
        assertThat(result(pnlAfter, "Gross profit").subtract(result(pnlBefore, "Gross profit"))).isEqualByComparingTo("1050");
    }

    @Test
    void balanceSheetBalances() throws Exception {
        mvc.perform(get("/reports/balance-sheet").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true));
    }

    @Test
    void cashierCannotSeeReports() throws Exception {
        String cashier = readyUser("CASHIER");
        String today = LocalDate.now().toString();
        mvc.perform(get("/reports/sales").param("from", today).param("to", today).header("Authorization", "Bearer " + cashier))
                .andExpect(status().isForbidden());
        mvc.perform(get("/reports/profit-and-loss").param("from", today).param("to", today)
                .header("Authorization", "Bearer " + cashier)).andExpect(status().isForbidden());
    }

    @Test
    void stockAndCustomersOwingAnswer() throws Exception {
        String admin = adminToken();
        mvc.perform(get("/reports/stock").header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.slowDays").value(60));
        mvc.perform(get("/reports/customers-owing").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
    }
}
