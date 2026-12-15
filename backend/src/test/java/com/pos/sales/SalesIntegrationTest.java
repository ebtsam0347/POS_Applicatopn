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

class SalesIntegrationTest extends IntegrationTestBase {

    /** Product priced 2500 with 10 pieces bought at 1200; returns the variant id. */
    private long stockedItem(String admin) throws Exception {
        String article = "SAL" + SEQ.incrementAndGet() + "X" + System.nanoTime() % 100000;
        MvcResult p = mvc.perform(post("/catalog/products").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleCode\":\"" + article + "\",\"name\":\"Polo Shirt\",\"price\":2500}"))
                .andExpect(status().isCreated()).andReturn();
        long variant = ((Integer) JsonPath.read(body(p), "$.variants[0].id")).longValue();
        MvcResult s = mvc.perform(post("/suppliers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("name", "Sales Supplier " + SEQ.incrementAndGet() + System.nanoTime())))
                .andExpect(status().isCreated()).andReturn();
        long supplier = ((Integer) JsonPath.read(body(s), "$.id")).longValue();
        mvc.perform(post("/inventory/purchases").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplier + ",\"date\":\"" + LocalDate.now() + "\",\"lines\":[{\"variantId\":"
                                + variant + ",\"qty\":10,\"unitCost\":1200}]}"))
                .andExpect(status().isCreated());
        return variant;
    }

    private void openShift(String cashier, String opening) throws Exception {
        mvc.perform(post("/sales/shifts").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"openingCash\":" + opening + "}"))
                .andExpect(status().isCreated());
    }

    private ResultActions sell(String cashier, String key, String body) throws Exception {
        return mvc.perform(post("/sales/invoices").header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"" + key + "\"," + body + "}"));
    }

    private static String line(long variant, int qty) {
        return "{\"variantId\":" + variant + ",\"qty\":" + qty + "}";
    }

    private int stock(long variant) {
        Integer q = jdbc.queryForObject("""
                select coalesce(sum(qty), 0) from inventory.stock_levels where variant_id = ?""", Integer.class, variant);
        return q == null ? 0 : q;
    }

    private BigDecimal balance(String systemKey) {
        return jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = ?""", BigDecimal.class, systemKey);
    }

    private BigDecimal entryLine(long invoiceId, String systemKey, String side) {
        return jdbc.queryForObject("select coalesce(sum(l." + side + "), 0) from accounting.journal_lines l "
                + "join accounting.journal_entries e on e.id = l.entry_id "
                + "join accounting.accounts a on a.id = l.account_id and a.system_key = ? "
                + "where e.source_type = 'SALE' and e.source_id = ?", BigDecimal.class, systemKey, invoiceId);
    }

    /** Every bill's entry balances and the Inventory account equals the stock value. */
    @AfterEach
    void booksStillAddUp() {
        BigDecimal debit = jdbc.queryForObject("select coalesce(sum(debit), 0) from accounting.journal_lines", BigDecimal.class);
        BigDecimal credit = jdbc.queryForObject("select coalesce(sum(credit), 0) from accounting.journal_lines", BigDecimal.class);
        assertThat(debit).isEqualByComparingTo(credit);
        BigDecimal stockValue = jdbc.queryForObject("select coalesce(sum(value), 0) from inventory.stock_movements",
                BigDecimal.class);
        assertThat(balance("INVENTORY")).isEqualByComparingTo(stockValue);
    }

    @Test
    void cashSaleWithChangePostsSalesCostAndStock() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier, "1000");

        MvcResult r = sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 2) + "],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":6000}]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gross").value(5000.0))
                .andExpect(jsonPath("$.total").value(5000.0))
                .andExpect(jsonPath("$.changeDue").value(1000.0))
                .andExpect(jsonPath("$.payments[0].amount").value(5000.0))
                .andExpect(jsonPath("$.lines[0].label").value("Polo Shirt"))
                .andReturn();
        long id = ((Integer) JsonPath.read(body(r), "$.id")).longValue();

        assertThat(stock(item)).isEqualTo(8);
        assertThat(entryLine(id, "CASH", "debit")).isEqualByComparingTo("5000");
        assertThat(entryLine(id, "SALES", "credit")).isEqualByComparingTo("5000");
        assertThat(entryLine(id, "COGS", "debit")).isEqualByComparingTo("2400");
        assertThat(entryLine(id, "INVENTORY", "credit")).isEqualByComparingTo("2400");
    }

    @Test
    void sameIdempotencyKeyReturnsTheSameBillAndSellsOnce() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier, "0");
        String key = UUID.randomUUID().toString();
        String body = "\"lines\":[" + line(item, 1) + "],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]";

        String first = JsonPath.read(body(sell(cashier, key, body).andExpect(status().isCreated()).andReturn()), "$.invoiceNo");
        String second = JsonPath.read(body(sell(cashier, key, body).andExpect(status().isCreated()).andReturn()), "$.invoiceNo");

        assertThat(second).isEqualTo(first);
        assertThat(stock(item)).isEqualTo(9);
    }

    @Test
    void cannotSellWithoutAShiftOrMoreThanInStock() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        String body = "\"lines\":[" + line(item, 1) + "],\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]";

        sell(cashier, UUID.randomUUID().toString(), body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHIFT_NOT_OPEN"));

        openShift(cashier, "0");
        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 11) + "],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":30000}]")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(stock(item)).isEqualTo(10);
        assertThat(jdbc.queryForObject("select count(*) from sales.invoices where cashier = (select username from auth.users "
                + "order by id desc limit 1)", Integer.class)).isZero();
    }

    @Test
    void underpaymentAndCardChangeAreRefused() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier, "0");

        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2000}]")
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("PAYMENT_SHORT"));
        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CARD\",\"amount\":3000}]")
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("PAYMENT_OVER"));
    }

    @Test
    void splitPaymentAndBillDiscountWithRounding() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        // 3 × 2500 = 7500, 3.33% off = 249.75 → 7250.25, rounded to 7250
        String cashier = readyUser("MANAGER");
        openShift(cashier, "0");
        MvcResult r = sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 3) + "],"
                + "\"billDiscountPercent\":3.33,"
                + "\"payments\":[{\"methodCode\":\"CARD\",\"amount\":5000,\"reference\":\"1234\"},"
                + "{\"methodCode\":\"CASH\",\"amount\":2500}]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discount").value(249.75))
                .andExpect(jsonPath("$.roundOff").value(-0.25))
                .andExpect(jsonPath("$.total").value(7250.0))
                .andExpect(jsonPath("$.changeDue").value(250.0))
                .andReturn();
        long id = ((Integer) JsonPath.read(body(r), "$.id")).longValue();
        assertThat(entryLine(id, "CARD_RECEIVABLE", "debit")).isEqualByComparingTo("5000");
        assertThat(entryLine(id, "CASH", "debit")).isEqualByComparingTo("2250");
        assertThat(entryLine(id, "DISCOUNT_ALLOWED", "debit")).isEqualByComparingTo("249.75");
        assertThat(entryLine(id, "ROUND_OFF", "debit")).isEqualByComparingTo("0.25");
        assertThat(entryLine(id, "SALES", "credit")).isEqualByComparingTo("7500");
    }

    @Test
    void discountAboveCashierLimitNeedsManagerApproval() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier, "0");
        String body = "\"lines\":[{\"variantId\":" + item + ",\"qty\":1,\"discountPercent\":20}],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2000}]";

        sell(cashier, UUID.randomUUID().toString(), body)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DISCOUNT_NEEDS_APPROVAL"));

        MvcResult ok = mvc.perform(post("/auth/override").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", "admin", "password", ADMIN_PASSWORD,
                                "permission", "sales.discounts.override", "action", "sale.discount")))
                .andExpect(status().isOk()).andReturn();
        String token = JsonPath.read(body(ok), "$.overrideToken");
        sell(cashier, UUID.randomUUID().toString(), body.replace("\"payments\"", "\"overrideToken\":\"" + token + "\",\"payments\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountApprovedBy").value("admin"))
                .andExpect(jsonPath("$.total").value(2000.0));
    }

    @Test
    void saleOnAccountRespectsTheCreditLimit() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        MvcResult c = mvc.perform(post("/customers").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bilal Khan\",\"phone\":\"0300" + (1000000 + SEQ.incrementAndGet()) + "\",\"creditLimit\":3000}"))
                .andExpect(status().isCreated()).andReturn();
        long customer = ((Integer) JsonPath.read(body(c), "$.id")).longValue();
        String cashier = readyUser("CASHIER");
        openShift(cashier, "0");

        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CREDIT\",\"amount\":2500}]")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CUSTOMER_REQUIRED"));
        sell(cashier, UUID.randomUUID().toString(), "\"customerId\":" + customer + ",\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CREDIT\",\"amount\":2500}]")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.customerName").value("Bilal Khan"));
        sell(cashier, UUID.randomUUID().toString(), "\"customerId\":" + customer + ",\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CREDIT\",\"amount\":2500}]")
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("CREDIT_LIMIT"));

        BigDecimal owes = jdbc.queryForObject("""
                select sum(l.debit) - sum(l.credit) from accounting.journal_lines l
                where l.party_type = 'CUSTOMER' and l.party_id = ?""", BigDecimal.class, customer);
        assertThat(owes).isEqualByComparingTo("2500");
    }

    @Test
    void shiftCloseCountsTheDrawerAndPostsTheShortage() throws Exception {
        String admin = adminToken();
        long item = stockedItem(admin);
        String cashier = readyUser("CASHIER");
        openShift(cashier, "1000");
        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":3000}]").andExpect(status().isCreated());
        long expenseAccount = jdbc.queryForObject("select id from accounting.accounts where code = '6900'", Long.class);
        mvc.perform(post("/sales/shifts/current/cash").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"OUT\",\"amount\":200,\"accountId\":" + expenseAccount + ",\"reason\":\"Tea\"}"))
                .andExpect(status().isCreated());

        MvcResult cur = mvc.perform(get("/sales/shifts/current").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk()).andReturn();
        long shift = ((Integer) JsonPath.read(body(cur), "$.id")).longValue();
        // 1000 float + 2500 cash sale − 200 tea = 3300 expected
        mvc.perform(get("/sales/shifts/" + shift + "/summary").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bills").value(1))
                .andExpect(jsonPath("$.expectedCash").value(3300.0));

        BigDecimal shortBefore = balance("CASH_SHORT");
        mvc.perform(post("/sales/shifts/" + shift + "/close").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"countedCash\":3250}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shift.status").value("CLOSED"))
                .andExpect(jsonPath("$.shift.difference").value(-50.0));
        assertThat(balance("CASH_SHORT").subtract(shortBefore)).isEqualByComparingTo("50");

        sell(cashier, UUID.randomUUID().toString(), "\"lines\":[" + line(item, 1) + "],"
                + "\"payments\":[{\"methodCode\":\"CASH\",\"amount\":2500}]")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIFT_NOT_OPEN"));
    }

    @Test
    void stockKeeperCannotSell() throws Exception {
        String keeper = readyUser("STOCK_KEEPER");
        mvc.perform(get("/sales/till").header("Authorization", "Bearer " + keeper)).andExpect(status().isForbidden());
    }
}
