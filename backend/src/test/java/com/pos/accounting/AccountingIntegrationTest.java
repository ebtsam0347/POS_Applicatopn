package com.pos.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.IntegrationTestBase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class AccountingIntegrationTest extends IntegrationTestBase {

    @Autowired TransactionTemplate tx;

    private long account(String code) {
        return jdbc.queryForObject("select id from accounting.accounts where code = ?", Long.class, code);
    }

    private String voucher(LocalDate date, long debitAccount, String debit, long creditAccount, String credit) {
        return "{\"date\":\"" + date + "\",\"narration\":\"Test voucher\",\"lines\":["
                + "{\"accountId\":" + debitAccount + ",\"debit\":" + debit + "},"
                + "{\"accountId\":" + creditAccount + ",\"credit\":" + credit + "}]}";
    }

    private ResultActions postVoucher(String token, String body) throws Exception {
        return mvc.perform(post("/accounting/journal").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private BigDecimal net(long accountId) {
        return jdbc.queryForObject("select coalesce(sum(debit) - sum(credit), 0) from accounting.journal_lines "
                + "where account_id = ?", BigDecimal.class, accountId);
    }

    @Test
    void balancedVoucherPostsAndTrialBalanceStaysEqual() throws Exception {
        String admin = adminToken();
        long rent = account("6100");
        long cash = account("1110");
        BigDecimal before = net(rent);

        postVoucher(admin, voucher(LocalDate.now(), rent, "45000", cash, "45000"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entryNo").value(org.hamcrest.Matchers.startsWith("JE-")))
                .andExpect(jsonPath("$.lines.length()").value(2));

        assertThat(net(rent).subtract(before)).isEqualByComparingTo("45000");
        mvc.perform(get("/accounting/reports/trial-balance").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.balanced").value(true));
    }

    @Test
    void unbalancedOneSidedAndGroupAccountsAreRefused() throws Exception {
        String admin = adminToken();
        long rent = account("6100");
        long cash = account("1110");
        postVoucher(admin, voucher(LocalDate.now(), rent, "100", cash, "90"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_BALANCED"));
        postVoucher(admin, "{\"date\":\"" + LocalDate.now() + "\",\"narration\":\"x\",\"lines\":["
                + "{\"accountId\":" + rent + ",\"debit\":10,\"credit\":10},{\"accountId\":" + cash + ",\"credit\":0}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LINE_ONE_SIDE"));
        postVoucher(admin, voucher(LocalDate.now(), account("6000"), "100", cash, "100"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_POSTABLE"));
    }

    @Test
    void reversalCancelsTheEntryAndCanHappenOnce() throws Exception {
        String admin = adminToken();
        long drawings = account("3200");
        long cash = account("1110");
        BigDecimal before = net(drawings);
        MvcResult r = postVoucher(admin, voucher(LocalDate.now(), drawings, "5000", cash, "5000"))
                .andExpect(status().isCreated()).andReturn();
        Integer id = JsonPath.read(body(r), "$.id");

        mvc.perform(post("/accounting/journal/" + id + "/reverse").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Typed by mistake\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reversalOfId").value(id));
        assertThat(net(drawings)).isEqualByComparingTo(before);
        mvc.perform(get("/accounting/journal/" + id).header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.status").value("REVERSED"));

        mvc.perform(post("/accounting/journal/" + id + "/reverse").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"again\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_REVERSED"));
    }

    @Test
    void databaseRefusesEditingPostedLines() throws Exception {
        postVoucher(adminToken(), voucher(LocalDate.now(), account("6120"), "1200", account("1110"), "1200"))
                .andExpect(status().isCreated());
        assertThatThrownBy(() -> jdbc.update("update accounting.journal_lines set debit = debit + 1 "
                + "where id = (select max(id) from accounting.journal_lines)"))
                .hasMessageContaining("can't be changed");
        assertThatThrownBy(() -> jdbc.update("delete from accounting.journal_lines "
                + "where id = (select max(id) from accounting.journal_lines)"))
                .hasMessageContaining("can't be changed");
    }

    @Test
    void databaseRefusesAnUnbalancedEntryAtCommit() {
        long main = jdbc.queryForObject("select id from core.branches where code = 'MAIN'", Long.class);
        long cash = account("1110");
        long sales = account("4100");
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            Long entryId = jdbc.queryForObject("""
                    insert into accounting.journal_entries (entry_no, entry_date, branch_id, source_type, narration,
                        total, posted_at, posted_by)
                    values ('TEST-UNBAL-' || floor(random() * 1e9)::text, current_date, ?, 'TEST', 'bypass', 100, now(), 'test')
                    returning id""", Long.class, main);
            jdbc.update("insert into accounting.journal_lines (entry_id, line_no, account_id, debit, credit, entry_date, branch_id) "
                    + "values (?, 1, ?, 100, 0, current_date, ?)", entryId, cash, main);
            jdbc.update("insert into accounting.journal_lines (entry_id, line_no, account_id, debit, credit, entry_date, branch_id) "
                    + "values (?, 2, ?, 0, 99, current_date, ?)", entryId, sales, main);
        })).rootCause().hasMessageContaining("not balanced");
    }

    @Test
    void closedMonthTakesNoPostings() throws Exception {
        String admin = adminToken();
        YearMonth last = YearMonth.now().minusMonths(1);
        mvc.perform(post("/accounting/periods/" + last.getYear() + "/" + last.getMonthValue() + "/close")
                .header("Authorization", "Bearer " + admin));
        try {
            postVoucher(admin, voucher(last.atDay(15), account("6100"), "10", account("1110"), "10"))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("PERIOD_CLOSED"));
        } finally {
            mvc.perform(post("/accounting/periods/" + last.getYear() + "/" + last.getMonthValue() + "/reopen")
                    .param("reason", "test").header("Authorization", "Bearer " + admin));
        }
    }

    @Test
    void cashierCannotPostVouchers() throws Exception {
        postVoucher(readyUser("CASHIER"), voucher(LocalDate.now(), account("6100"), "10", account("1110"), "10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void ledgerRunningBalanceEndsAtTheAccountBalance() throws Exception {
        String admin = adminToken();
        long wallet = account("1130");
        long capital = account("3100");
        postVoucher(admin, voucher(LocalDate.now(), wallet, "700", capital, "700")).andExpect(status().isCreated());
        postVoucher(admin, voucher(LocalDate.now(), capital, "200", wallet, "200")).andExpect(status().isCreated());
        MvcResult r = mvc.perform(get("/accounting/reports/ledger/" + wallet).param("from", "2000-01-01")
                        .header("Authorization", "Bearer " + admin)).andExpect(status().isOk()).andReturn();
        Number closing = JsonPath.read(body(r), "$.closingBalance");
        assertThat(new BigDecimal(closing.toString())).isEqualByComparingTo(net(wallet));
    }
}
