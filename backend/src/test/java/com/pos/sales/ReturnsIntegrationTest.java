package com.pos.sales;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class ReturnsIntegrationTest extends IntegrationTestBase {

    /** Product priced 2500 with 10 pieces bought at 1200; returns the variant id. */
    private long stockedItem(String admin) throws Exception {
        String article = "RET" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Chino\",\"price\":2500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Integer) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        MvcResult s = mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("name", "Returns Supplier " + SEQ.incrementAndGet() + System.nanoTime())))
                .andExpect(status().isCreated()).andReturn();
        long supplier = ((Integer) JsonPath.read(body(s), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                                + variant + ",\"qty\":10,\"unitCost\":1200}]}"))
                .andExpect(status().isCreated());
        return variant;
    }

    private long customer(String admin, String limit) throws Exception {
        MvcResult c = mvc.perform(post("/customers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hamza\",\"phone\":\"0301" + (1000000 + SEQ.incrementAndGet()) + "\",\"creditLimit\":" + limit + "}"))
                .andExpect(status().isCreated()).andReturn();
        return ((Integer) JsonPath.read(body(c), "$.id")).longValue();
    }

    private void openShift(String user) throws Exception {
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + user)
                .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":1000}")).andExpect(status().isCreated());
    }

    /** Sells; returns the bill JSON. */
    private String sell(String user, String body) throws Exception {
        return body(mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\"," + body + "}"))
                .andExpect(status().isCreated()).andReturn());
    }

    private ResultActions returnItems(String user, long invoice, long line, int qty, String method, String extra) throws Exception {
        return mvc.perform(post("/sales/returns").header("Authorization", "Bearer " + user)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"invoiceId\":" + invoice + ",\"lines\":[{\"invoiceLineId\":"
                        + line + ",\"qty\":" + qty + "}],\"refundMethod\":\"" + method + "\",\"reason\":\"Wrong size\"" + extra + "}"));
    }

    private static long id(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    private int stock(long variant) {
        Integer q = jdbc.queryForObject("select coalesce(sum(qty), 0) from inventory.stock_levels where variant_id = ?",
                Integer.class, variant);
        return q == null ? 0 : q;
    }

    private BigDecimal owes(long customer) {
        return jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_RECEIVABLE'
                where l.party_type = 'CUSTOMER' and l.party_id = ?""", BigDecimal.class, customer);
    }

    private BigDecimal expectedCash(String user) throws Exception {
        long shift = id(body(mvc.perform(get("/sales/shifts/current").header("Authorization", "Bearer " + user)).andReturn()), "$.id");
        String s = body(mvc.perform(get("/sales/shifts/" + shift + "/summary").header("Authorization", "Bearer " + user)).andReturn());
        return new BigDecimal(JsonPath.read(s, "$.expectedCash").toString());
    }

    @AfterEach
    void booksStillAddUp() {
        BigDecimal debit = jdbc.queryForObject("select coalesce(sum(debit), 0) from accounting.journal_lines", BigDecimal.class);
        BigDecimal credit = jdbc.queryForObject("select coalesce(sum(credit), 0) from accounting.journal_lines", BigDecimal.class);
        assertThat(debit).isEqualByComparingTo(credit);
        BigDecimal inventory = jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'INVENTORY'""", BigDecimal.class);
        BigDecimal stockValue = jdbc.queryForObject("select coalesce(sum(value), 0) from inventory.stock_movements", BigDecimal.class);
        assertThat(inventory).isEqualByComparingTo(stockValue);
    }

    @Test
    void cashReturnRefundsWhatWasPaidAndPutsStockBack() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        // 2 × 2500 with 10% off the bill = 4500
        String bill = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":2}],\"billDiscountPercent\":10,"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":4500}]");
        long invoice = id(bill, "$.id");
        long line = id(bill, "$.lines[0].id");
        assertThat(stock(item)).isEqualTo(8);
        assertThat(expectedCash(cashier)).isEqualByComparingTo("5500");

        returnItems(cashier, invoice, line, 1, "CASH", "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.gross").value(2500.0))
                .andExpect(jsonPath("$.discount").value(250.0))
                .andExpect(jsonPath("$.total").value(2250.0));
        assertThat(stock(item)).isEqualTo(9);
        assertThat(expectedCash(cashier)).isEqualByComparingTo("3250");

        returnItems(cashier, invoice, line, 1, "CASH", "").andExpect(status().isCreated()).andExpect(jsonPath("$.total").value(2250.0));
        returnItems(cashier, invoice, line, 1, "CASH", "").andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("RETURN_TOO_MANY"));
        mvc.perform(get("/sales/invoices/" + invoice).header("Authorization", "Bearer " + cashier))
                .andExpect(jsonPath("$.lines[0].returnedQty").value(2))
                .andExpect(jsonPath("$.returns.length()").value(2));
    }

    @Test
    void creditNoteFromAReturnPaysForTheExchange() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        String bill = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":1}],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]");
        String ret = body(returnItems(cashier, id(bill, "$.id"), id(bill, "$.lines[0].id"), 1, "STORE_CREDIT", "")
                .andExpect(status().isCreated()).andReturn());
        String note = JsonPath.read(ret, "$.creditNoteNo");
        assertThat(note).isNotBlank();

        // Exchange for 2 pieces: 2500 from the note, 2500 cash
        String exchange = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":2}],\"payments\":["
                + "{\"methodCode\":\"STORE_CREDIT\",\"amount\":2500,\"reference\":\"" + note + "\"},"
                + "{\"methodCode\":\"CASH\",\"amount\":2500}]");
        assertThat(JsonPath.<String>read(exchange, "$.payments[0].reference")).isEqualTo(note);
        mvc.perform(get("/sales/credit-notes/" + note).header("Authorization", "Bearer " + cashier))
                .andExpect(jsonPath("$.balance").value(0.0));

        mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"" + UUID.randomUUID() + "\",\"lines\":[{\"variantId\":" + item + ",\"qty\":1}],"
                                + "\"payments\":[{\"methodCode\":\"STORE_CREDIT\",\"amount\":2500,\"reference\":\"" + note + "\"}]}"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("CREDIT_NOTE_BALANCE"));
    }

    @Test
    void returnOfACreditSaleComesOffTheAccountAndPaymentsReduceIt() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        long cust = customer(admin, "10000");
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        String bill = sell(cashier, "\"customerId\":" + cust + ",\"lines\":[{\"variantId\":" + item + ",\"qty\":2}],"
                + "\"payments\":[{\"methodCode\":\"CREDIT\",\"amount\":5000}]");
        assertThat(owes(cust)).isEqualByComparingTo("5000");

        returnItems(cashier, id(bill, "$.id"), id(bill, "$.lines[0].id"), 1, "ACCOUNT", "").andExpect(status().isCreated());
        assertThat(owes(cust)).isEqualByComparingTo("2500");

        BigDecimal before = expectedCash(cashier);
        mvc.perform(post("/sales/customer-receipts").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + cust + ",\"methodCode\":\"CASH\",\"amount\":1000}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stillOwes").value(1500.0));
        assertThat(owes(cust)).isEqualByComparingTo("1500");
        assertThat(expectedCash(cashier).subtract(before)).isEqualByComparingTo("1000");

        mvc.perform(post("/sales/customer-receipts").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + cust + ",\"methodCode\":\"CASH\",\"amount\":2000}"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("MORE_THAN_OWED"));

        // A walk-in bill can't be refunded to an account
        String walkIn = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":1}],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]");
        returnItems(cashier, id(walkIn, "$.id"), id(walkIn, "$.lines[0].id"), 1, "ACCOUNT", "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_NO_CUSTOMER"));
    }

    @Test
    void unpaidPiecesComeOffTheAccountNotOutOfTheDrawer() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        long cust = customer(admin, "10000");
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        String bill = sell(cashier, "\"customerId\":" + cust + ",\"lines\":[{\"variantId\":" + item + ",\"qty\":2}],"
                + "\"payments\":[{\"methodCode\":\"CREDIT\",\"amount\":5000}]");
        long invoice = id(bill, "$.id");
        long line = id(bill, "$.lines[0].id");

        // Nothing paid yet: no cash and no credit note, and nothing changes
        for (String method : new String[] {"CASH", "STORE_CREDIT"}) {
            returnItems(cashier, invoice, line, 1, method, "")
                    .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("REFUND_NOT_PAID"));
        }
        assertThat(stock(item)).isEqualTo(8);
        assertThat(expectedCash(cashier)).isEqualByComparingTo("1000");

        // One of the two pieces paid off: that much can come back in cash, the other can't
        mvc.perform(post("/sales/customer-receipts").header("Authorization", "Bearer " + cashier).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + cust + ",\"methodCode\":\"CASH\",\"amount\":2500}"))
                .andExpect(status().isCreated());
        returnItems(cashier, invoice, line, 1, "CASH", "").andExpect(status().isCreated());
        returnItems(cashier, invoice, line, 1, "CASH", "")
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("REFUND_NOT_PAID"));
        returnItems(cashier, invoice, line, 1, "ACCOUNT", "").andExpect(status().isCreated());
        assertThat(owes(cust)).isEqualByComparingTo("0");
        assertThat(expectedCash(cashier)).isEqualByComparingTo("1000");
    }

    @Test
    void oldBillsNeedAManagerToTakeThemBack() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        String bill = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":1}],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]");
        long invoice = id(bill, "$.id");
        jdbc.update("update sales.invoices set invoice_date = current_date - 30 where id = ?", invoice);

        returnItems(cashier, invoice, id(bill, "$.lines[0].id"), 1, "STORE_CREDIT", "")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("RETURN_NEEDS_APPROVAL"));
        String token = JsonPath.read(body(mvc.perform(post("/auth/override").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", "admin", "password", ADMIN_PASSWORD, "permission", "sales.returns.write",
                                "action", "sale.return")))
                .andExpect(status().isOk()).andReturn()), "$.overrideToken");
        returnItems(cashier, invoice, id(bill, "$.lines[0].id"), 1, "STORE_CREDIT", ",\"overrideToken\":\"" + token + "\"")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.approvedBy").value("admin"));
    }

    @Test
    void voidPutsEverythingBackAndNeedsApprovalForACashier() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier);
        BigDecimal salesBefore = jdbc.queryForObject("""
                select coalesce(sum(l.credit) - sum(l.debit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'SALES'""", BigDecimal.class);
        String bill = sell(cashier, "\"lines\":[{\"variantId\":" + item + ",\"qty\":3}],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":7500}]");
        long invoice = id(bill, "$.id");
        assertThat(stock(item)).isEqualTo(7);

        mvc.perform(post("/sales/invoices/" + invoice + "/void").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Rung up twice\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("VOID_NEEDS_APPROVAL"));
        String token = JsonPath.read(body(mvc.perform(post("/auth/override").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", "admin", "password", ADMIN_PASSWORD, "permission", "sales.invoices.void",
                                "action", "sale.void")))
                .andExpect(status().isOk()).andReturn()), "$.overrideToken");
        mvc.perform(post("/sales/invoices/" + invoice + "/void").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Rung up twice\",\"overrideToken\":\"" + token + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOIDED"))
                .andExpect(jsonPath("$.voidReason").value("Rung up twice"));

        assertThat(stock(item)).isEqualTo(10);
        BigDecimal salesAfter = jdbc.queryForObject("""
                select coalesce(sum(l.credit) - sum(l.debit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'SALES'""", BigDecimal.class);
        assertThat(salesAfter).isEqualByComparingTo(salesBefore);
        assertThat(expectedCash(cashier)).isEqualByComparingTo("1000");

        mvc.perform(post("/sales/invoices/" + invoice + "/void").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"again\"}"))
                .andExpect(status().isConflict());
    }
}
