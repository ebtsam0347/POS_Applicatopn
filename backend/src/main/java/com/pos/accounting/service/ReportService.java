package com.pos.accounting.service;

import com.pos.accounting.dto.response.LedgerDto;
import com.pos.accounting.dto.response.TrialBalanceDto;
import com.pos.accounting.entity.Account;
import com.pos.accounting.repository.AccountRepository;
import com.pos.common.error.ApiException;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only reports straight from journal_lines; nothing is stored. */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;

    /** Debit minus credit per account up to and including asOf. */
    Map<Long, BigDecimal> rawBalances(LocalDate asOf, Long branchId) {
        long b = branchId == null ? 0 : branchId;
        Map<Long, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                select account_id, sum(debit) - sum(credit) as net
                from accounting.journal_lines
                where entry_date <= ? and (? = 0 or branch_id = ?)
                group by account_id
                """, rs -> {
            out.put(rs.getLong("account_id"), rs.getBigDecimal("net"));
        }, Date.valueOf(asOf), b, b);
        return out;
    }

    /** Balance per account, positive on the account's normal side. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> signedBalances(LocalDate asOf, Long branchId) {
        Map<Long, BigDecimal> raw = rawBalances(asOf, branchId);
        Map<Long, BigDecimal> out = new HashMap<>();
        for (Account a : accounts.findAllById(raw.keySet())) {
            BigDecimal net = raw.get(a.getId());
            out.put(a.getId(), a.getNormalSide() == Account.Side.DEBIT ? net : net.negate());
        }
        return out;
    }

    @Transactional(readOnly = true)
    public TrialBalanceDto trialBalance(LocalDate asOf, Long branchId) {
        Map<Long, BigDecimal> raw = rawBalances(asOf, branchId);
        List<TrialBalanceDto.Row> rows = new ArrayList<>();
        BigDecimal td = BigDecimal.ZERO;
        BigDecimal tc = BigDecimal.ZERO;
        for (Account a : accounts.findAllByOrderByCodeAsc()) {
            BigDecimal net = raw.get(a.getId());
            if (net == null || net.signum() == 0) continue;
            BigDecimal d = net.signum() > 0 ? net : BigDecimal.ZERO;
            BigDecimal c = net.signum() < 0 ? net.negate() : BigDecimal.ZERO;
            td = td.add(d);
            tc = tc.add(c);
            rows.add(new TrialBalanceDto.Row(a.getId(), a.getCode(), a.getName(), a.getType().name(), d, c));
        }
        return new TrialBalanceDto(asOf, branchId, rows, td, tc, td.compareTo(tc) == 0);
    }

    @Transactional(readOnly = true)
    public LedgerDto ledger(long accountId, LocalDate from, LocalDate to, Long branchId) {
        if (from.isAfter(to)) {
            throw ApiException.badRequest("DATE_RANGE", "The start date is after the end date.");
        }
        Account a = accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("ACCOUNT_NOT_FOUND", "Account not found."));
        long b = branchId == null ? 0 : branchId;
        int sign = a.getNormalSide() == Account.Side.DEBIT ? 1 : -1;
        BigDecimal opening = jdbc.queryForObject("""
                select coalesce(sum(debit) - sum(credit), 0) from accounting.journal_lines
                where account_id = ? and entry_date < ? and (? = 0 or branch_id = ?)
                """, BigDecimal.class, accountId, Date.valueOf(from), b, b);
        BigDecimal[] running = {opening.multiply(BigDecimal.valueOf(sign))};
        BigDecimal[] totals = {BigDecimal.ZERO, BigDecimal.ZERO};
        List<LedgerDto.Row> rows = jdbc.query("""
                select l.entry_id, e.entry_no, l.entry_date, e.source_type, e.reference, e.narration, l.memo,
                       l.debit, l.credit
                from accounting.journal_lines l join accounting.journal_entries e on e.id = l.entry_id
                where l.account_id = ? and l.entry_date between ? and ? and (? = 0 or l.branch_id = ?)
                order by l.entry_date, l.entry_id, l.line_no
                """, (rs, i) -> {
            BigDecimal d = rs.getBigDecimal("debit");
            BigDecimal c = rs.getBigDecimal("credit");
            totals[0] = totals[0].add(d);
            totals[1] = totals[1].add(c);
            running[0] = running[0].add(d.subtract(c).multiply(BigDecimal.valueOf(sign)));
            return new LedgerDto.Row(rs.getLong("entry_id"), rs.getString("entry_no"),
                    rs.getDate("entry_date").toLocalDate(), rs.getString("source_type"), rs.getString("reference"),
                    rs.getString("narration"), rs.getString("memo"), d, c, running[0]);
        }, accountId, Date.valueOf(from), Date.valueOf(to), b, b);
        return new LedgerDto(a.getId(), a.getCode(), a.getName(), a.getNormalSide().name(), from, to,
                opening.multiply(BigDecimal.valueOf(sign)), totals[0], totals[1], running[0], rows);
    }
}
