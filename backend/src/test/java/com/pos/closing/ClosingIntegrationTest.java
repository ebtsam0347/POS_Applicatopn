package com.pos.closing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class ClosingIntegrationTest extends IntegrationTestBase {

    private long account(String code) {
        return jdbc.queryForObject("select id from accounting.accounts where code = ?", Long.class, code);
    }

    private long party(String admin, String path, String name) throws Exception {
        MvcResult r = mvc.perform(post(path).header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content(json("name", name + " " + SEQ.incrementAndGet() + System.nanoTime()))).andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(body(r), "$.id")).longValue();
    }

    private BigDecimal equity(String admin) throws Exception {
        String s = body(mvc.perform(get("/setup/opening").header("Authorization", "Bearer " + admin)).andExpect(status().isOk()).andReturn());
        return new BigDecimal(JsonPath.read(s, "$.openingEquityBalance").toString());
    }

    private ResultActions voucher(String admin, String date, long dr, long cr, int amount) throws Exception {
        return mvc.perform(post("/accounting/journal").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + date + "\",\"narration\":\"Test\",\"lines\":[{\"accountId\":" + dr + ",\"debit\":" + amount
                        + "},{\"accountId\":" + cr + ",\"credit\":" + amount + "}]}"));
    }

    @Test
    void openingBalancesPostAgainstOpeningEquityAndMoveToCapital() throws Exception {
        String admin = adminToken();
        long supplier = party(admin, "/suppliers", "Opening Supplier");
        long customer = party(admin, "/customers", "Opening Customer");
        BigDecimal before = equity(admin);

        mvc.perform(post("/setup/opening").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + LocalDate.now() + "\",\"accounts\":[{\"accountId\":" + account("1110") + ",\"debit\":50000}],"
                                + "\"suppliers\":[{\"partyId\":" + supplier + ",\"amount\":20000}],"
                                + "\"customers\":[{\"partyId\":" + customer + ",\"amount\":5000}]}"))
                .andExpect(status().isCreated());
        // 50000 cash + 5000 owed to us − 20000 we owe = 35000 owner's opening equity
        assertThat(equity(admin).subtract(before)).isEqualByComparingTo("35000");

        String owing = body(mvc.perform(get("/reports/customers-owing").header("Authorization", "Bearer " + admin)).andReturn());
        List<Object> owes = JsonPath.read(owing, "$[?(@.customerId == " + customer + ")].owes");
        assertThat(new BigDecimal(owes.get(0).toString())).isEqualByComparingTo("5000");

        // Stock and receivables can't be typed in here
        mvc.perform(post("/setup/opening").header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + LocalDate.now() + "\",\"accounts\":[{\"accountId\":" + account("1170") + ",\"debit\":100}]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("USE_OTHER_SCREEN"));

        mvc.perform(post("/setup/opening/move-to-capital").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"" + LocalDate.now() + "\"}")).andExpect(status().isCreated());
        assertThat(equity(admin)).isEqualByComparingTo("0");
    }

    @Test
    void yearEndMovesProfitToRetainedEarningsAndLocksTheYear() throws Exception {
        String admin = adminToken();
        long cash = account("1110");
        voucher(admin, "2016-03-10", cash, account("4300"), 1000).andExpect(status().isCreated());
        voucher(admin, "2016-04-05", account("6100"), cash, 300).andExpect(status().isCreated());

        String years = body(mvc.perform(get("/setup/years").header("Authorization", "Bearer " + admin)).andExpect(status().isOk()).andReturn());
        List<Object> ready = JsonPath.read(years, "$[?(@.startDate == '2015-07-01')].status");
        assertThat(ready).containsExactly("READY");

        String closed = body(mvc.perform(post("/setup/years/2015-07-01/close").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertThat(JsonPath.<String>read(closed, "$.status")).isEqualTo("CLOSED");
        assertThat(new BigDecimal(JsonPath.read(closed, "$.profit").toString())).isEqualByComparingTo("700");
        assertThat(JsonPath.<String>read(closed, "$.label")).isEqualTo("2015-16");

        // The year's profit and loss still reads 700; the balance sheet holds it in retained earnings
        String pnl = body(mvc.perform(get("/reports/profit-and-loss").param("from", "2015-07-01").param("to", "2016-06-30")
                .header("Authorization", "Bearer " + admin)).andReturn());
        List<Object> profit = JsonPath.read(pnl, "$.results[?(@.name == 'Net profit')].amount");
        assertThat(new BigDecimal(profit.get(0).toString())).isEqualByComparingTo("700");
        String bs = body(mvc.perform(get("/reports/balance-sheet").param("asOf", "2016-06-30")
                .header("Authorization", "Bearer " + admin)).andReturn());
        assertThat(JsonPath.<Boolean>read(bs, "$.balanced")).isTrue();
        List<Object> re = JsonPath.read(bs, "$.sections[?(@.key == 'equity')].lines[?(@.code == '3300')].amount");
        assertThat(new BigDecimal(re.get(0).toString())).isEqualByComparingTo("700");

        // Months are locked; closing twice is refused
        voucher(admin, "2016-01-15", account("6100"), cash, 10).andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/setup/years/2015-07-01/close").header("Authorization", "Bearer " + admin)).andExpect(status().isConflict());

        // Undo needs the last month open
        String undo = "{\"reason\":\"Missed a bill\"}";
        mvc.perform(post("/setup/years/2015-07-01/undo").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(undo)).andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/accounting/periods/2016/6/reopen").param("reason", "Missed a bill")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        mvc.perform(post("/setup/years/2015-07-01/undo").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(undo))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
    }

    @Test
    void readinessAndPermissions() throws Exception {
        mvc.perform(get("/setup/readiness").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.checks.length()").isNumber());
        String cashier = readyUser("CASHIER");
        mvc.perform(get("/setup/opening").header("Authorization", "Bearer " + cashier)).andExpect(status().isForbidden());
        mvc.perform(post("/setup/years/2015-07-01/close").header("Authorization", "Bearer " + cashier)).andExpect(status().isForbidden());
    }
}
