package com.pos.closing.service;

import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.accounting.service.PeriodService;
import com.pos.closing.dto.YearDto;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SettingsService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Year-end close for the user's branch. The closing entry, dated the last day of
 * the year, empties every income and expense account into Retained earnings and
 * moves Owner's drawings into Owner's capital. Then every month of that year is
 * closed. The profit and loss report leaves these entries out, so the year's
 * figures still read correctly; the balance sheet shows the profit in Retained earnings.
 */
@Service
@RequiredArgsConstructor
public class YearEndService {

    public static final String SOURCE = "YEAR_END";

    private final NamedParameterJdbcTemplate jdbc;
    private final JournalService journal;
    private final AccountService accounts;
    private final PeriodService periods;
    private final SettingsService settings;
    private final AuditService audit;

    /** Years from the first posting up to the current one, newest first. */
    @Transactional(readOnly = true)
    public List<YearDto> years() {
        long branch = CurrentUserHolder.require().branchId();
        LocalDate first = jdbc.queryForObject("select min(entry_date) from accounting.journal_entries where branch_id = :b",
                new MapSqlParameterSource("b", branch), LocalDate.class);
        LocalDate today = LocalDate.now();
        List<YearDto> out = new ArrayList<>();
        for (LocalDate start = yearStart(first == null ? today : first); !start.isAfter(today); start = start.plusYears(1)) {
            out.add(0, describe(branch, start));
        }
        return out;
    }

    @Transactional
    public YearDto close(LocalDate start) {
        long branch = CurrentUserHolder.require().branchId();
        start = checkStart(start);
        LocalDate end = start.plusYears(1).minusDays(1);
        if (!end.isBefore(LocalDate.now())) {
            throw ApiException.unprocessable("YEAR_NOT_ENDED", "This year ends on " + end + "; close it after that.");
        }
        if (liveYearEnd(branch, start) != null) {
            throw ApiException.conflict("YEAR_ALREADY_CLOSED", "This year is already closed.");
        }
        LocalDate earlier = start.minusYears(1);
        if (hasPostings(branch, earlier, start.minusDays(1)) && liveYearEnd(branch, earlier) == null) {
            throw ApiException.unprocessable("EARLIER_YEAR_OPEN", "Close the year starting " + earlier + " first.");
        }
        if (!periodOpen(YearMonth.from(end))) {
            throw ApiException.unprocessable("LAST_MONTH_CLOSED", "The closing entry goes on " + end + ", but "
                    + YearMonth.from(end) + " is closed. Reopen that month first (Accounts → Months).");
        }

        Map<Long, BigDecimal> net = movement(branch, start, end);
        List<PostLine> lines = new ArrayList<>();
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        for (Account a : accounts.all()) {
            BigDecimal dc = net.getOrDefault(a.getId(), BigDecimal.ZERO); // debit − credit
            if (dc.signum() == 0) continue;
            if (a.getType() == Account.Type.INCOME) income = income.subtract(dc);
            else if (a.getType() == Account.Type.EXPENSE) expenses = expenses.add(dc);
            else continue;
            lines.add(dc.signum() > 0 ? PostLine.credit(a.getId(), dc) : PostLine.debit(a.getId(), dc.negate()));
        }
        BigDecimal profit = income.subtract(expenses);
        long retained = accounts.bySystemKey("RETAINED_EARNINGS").getId();
        if (profit.signum() > 0) lines.add(PostLine.credit(retained, profit));
        if (profit.signum() < 0) lines.add(PostLine.debit(retained, profit.negate()));

        Account drawingsAcc = accounts.bySystemKey("OWNER_DRAWINGS");
        BigDecimal drawings = net.getOrDefault(drawingsAcc.getId(), BigDecimal.ZERO);
        if (drawings.signum() != 0) {
            long capital = accounts.bySystemKey("OWNER_CAPITAL").getId();
            if (drawings.signum() > 0) {
                lines.add(PostLine.debit(capital, drawings));
                lines.add(PostLine.credit(drawingsAcc.getId(), drawings));
            } else {
                lines.add(PostLine.debit(drawingsAcc.getId(), drawings.negate()));
                lines.add(PostLine.credit(capital, drawings.negate()));
            }
        }

        Long id = jdbc.queryForObject("""
                insert into accounting.year_ends (branch_id, start_date, end_date, income, expenses, profit, closed_at, closed_by)
                values (:b, :s, :e, :i, :x, :p, :at, :by) returning id""",
                new MapSqlParameterSource("b", branch).addValue("s", start).addValue("e", end).addValue("i", income)
                        .addValue("x", expenses).addValue("p", profit).addValue("at", Timestamp.valueOf(LocalDateTime.now()))
                        .addValue("by", CurrentUserHolder.actor()), Long.class);
        if (!lines.isEmpty()) {
            JournalEntry e = journal.post(new JournalService.PostRequest(end, branch, SOURCE, id, label(start),
                    "Year-end close " + label(start) + ": profit to retained earnings", lines, null));
            jdbc.update("update accounting.year_ends set journal_entry_id = :j where id = :id",
                    new MapSqlParameterSource("j", e.getId()).addValue("id", id));
        }
        // Lock every month of the year that is still open.
        for (YearMonth ym = YearMonth.from(start); !ym.isAfter(YearMonth.from(end)); ym = ym.plusMonths(1)) {
            if (periodOpen(ym)) periods.close(ym.getYear(), ym.getMonthValue());
        }
        audit.record("year-end.closed", "year_end", id, null, Map.of("year", label(start), "profit", profit));
        return describe(branch, start);
    }

    /** Reverses the closing entry; the year's last month has to be reopened first. */
    @Transactional
    public YearDto undo(LocalDate start, String reason) {
        long branch = CurrentUserHolder.require().branchId();
        start = checkStart(start);
        Map<String, Object> ye = liveYearEnd(branch, start);
        if (ye == null) throw ApiException.notFound("YEAR_NOT_CLOSED", "This year is not closed.");
        if (liveYearEnd(branch, start.plusYears(1)) != null) {
            throw ApiException.unprocessable("LATER_YEAR_CLOSED", "Undo the later year's close first.");
        }
        LocalDate end = start.plusYears(1).minusDays(1);
        if (!periodOpen(YearMonth.from(end))) {
            throw ApiException.unprocessable("LAST_MONTH_CLOSED", "Reopen " + YearMonth.from(end) + " first (Accounts → Months).");
        }
        Object entry = ye.get("journal_entry_id");
        if (entry != null) journal.reverse(((Number) entry).longValue(), "Year-end close undone: " + reason, end);
        jdbc.update("""
                update accounting.year_ends set status = 'UNDONE', undone_at = :at, undone_by = :by, undo_reason = :r
                where id = :id""", new MapSqlParameterSource("at", Timestamp.valueOf(LocalDateTime.now()))
                .addValue("by", CurrentUserHolder.actor()).addValue("r", reason).addValue("id", ye.get("id")));
        audit.record("year-end.undone", "year_end", ye.get("id"), reason, Map.of("year", label(start)));
        return describe(branch, start);
    }

    // ------------------------------------------------------------------ helpers

    private YearDto describe(long branch, LocalDate start) {
        LocalDate end = start.plusYears(1).minusDays(1);
        Map<String, Object> ye = liveYearEnd(branch, start);
        boolean lastOpen = periodOpen(YearMonth.from(end));
        if (ye != null) {
            String no = ye.get("journal_entry_id") == null ? null : jdbc.queryForObject(
                    "select entry_no from accounting.journal_entries where id = :id",
                    new MapSqlParameterSource("id", ye.get("journal_entry_id")), String.class);
            return new YearDto(label(start), start, end, "CLOSED", (BigDecimal) ye.get("income"), (BigDecimal) ye.get("expenses"),
                    (BigDecimal) ye.get("profit"), BigDecimal.ZERO, ((Number) ye.get("id")).longValue(), no,
                    (String) ye.get("closed_by"), ((Timestamp) ye.get("closed_at")).toLocalDateTime(), lastOpen);
        }
        Map<Long, BigDecimal> net = movement(branch, start, end);
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        for (Account a : accounts.all()) {
            BigDecimal dc = net.getOrDefault(a.getId(), BigDecimal.ZERO);
            if (a.getType() == Account.Type.INCOME) income = income.subtract(dc);
            if (a.getType() == Account.Type.EXPENSE) expenses = expenses.add(dc);
        }
        BigDecimal drawings = net.getOrDefault(accounts.bySystemKey("OWNER_DRAWINGS").getId(), BigDecimal.ZERO);
        return new YearDto(label(start), start, end, end.isBefore(LocalDate.now()) ? "READY" : "OPEN", income, expenses,
                income.subtract(expenses), drawings, null, null, null, null, lastOpen);
    }

    /** Debit minus credit per account for the year, leaving out earlier closing entries. */
    private Map<Long, BigDecimal> movement(long branch, LocalDate from, LocalDate to) {
        Map<Long, BigDecimal> out = new java.util.HashMap<>();
        jdbc.query("""
                select l.account_id, sum(l.debit) - sum(l.credit)
                from accounting.journal_lines l join accounting.journal_entries e on e.id = l.entry_id
                where l.branch_id = :b and l.entry_date between :f and :t
                  and e.source_type <> 'YEAR_END'
                  and not exists (select 1 from accounting.journal_entries o where o.id = e.reversal_of_id and o.source_type = 'YEAR_END')
                group by l.account_id""",
                new MapSqlParameterSource("b", branch).addValue("f", from).addValue("t", to),
                rs -> {
                    out.put(rs.getLong(1), rs.getBigDecimal(2));
                });
        return out;
    }

    private Map<String, Object> liveYearEnd(long branch, LocalDate start) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select * from accounting.year_ends where branch_id = :b and start_date = :s and status = 'POSTED'""",
                new MapSqlParameterSource("b", branch).addValue("s", start));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean hasPostings(long branch, LocalDate from, LocalDate to) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from accounting.journal_entries where branch_id = :b and entry_date between :f and :t)""",
                new MapSqlParameterSource("b", branch).addValue("f", from).addValue("t", to), Boolean.class));
    }

    private boolean periodOpen(YearMonth ym) {
        String s = jdbc.query("select status from accounting.fiscal_periods where year = :y and month = :m",
                new MapSqlParameterSource("y", ym.getYear()).addValue("m", ym.getMonthValue()),
                rs -> rs.next() ? rs.getString(1) : "OPEN");
        return "OPEN".equals(s);
    }

    private int startMonth() {
        return settings.getInt("accounting.year-start-month", 7);
    }

    /** First day of the financial year that contains this date. */
    LocalDate yearStart(LocalDate d) {
        LocalDate s = LocalDate.of(d.getYear(), startMonth(), 1);
        return s.isAfter(d) ? s.minusYears(1) : s;
    }

    private LocalDate checkStart(LocalDate start) {
        if (!start.equals(yearStart(start))) {
            throw ApiException.badRequest("NOT_YEAR_START", "A financial year starts on the 1st of month " + startMonth() + ".");
        }
        return start;
    }

    private String label(LocalDate start) {
        return start.getMonthValue() == 1 ? String.valueOf(start.getYear())
                : start.getYear() + "-" + String.valueOf(start.getYear() + 1).substring(2);
    }
}
