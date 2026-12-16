package com.pos.reports.service;

import com.pos.accounting.entity.Account;
import com.pos.accounting.repository.AccountRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.repository.BranchRepository;
import com.pos.reports.dto.FinancialStatementDto;
import com.pos.reports.dto.FinancialStatementDto.Line;
import com.pos.reports.dto.FinancialStatementDto.Section;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Profit and loss and balance sheet from the journal. Sections follow the chart of
 * accounts: income under 4000 (other income under 4300), cost of sales under 5000,
 * expenses under 6000. Nothing is stored; every figure comes from posted lines.
 */
@Service
@RequiredArgsConstructor
public class FinancialStatementService {

    private final NamedParameterJdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final BranchRepository branches;

    /** Profit and loss between two dates, for one branch or (with branches.all and branchId = 0) all. */
    @Transactional(readOnly = true)
    public FinancialStatementDto profitAndLoss(LocalDate from, LocalDate to, Long branchId) {
        if (from.isAfter(to)) throw ApiException.badRequest("BAD_RANGE", "The start date is after the end date.");
        long branch = branch(branchId);
        Map<Long, BigDecimal> net = movement(from, to, branch, true);
        Map<Long, Account> all = byId();

        List<Line> revenue = lines(all, net, a -> a.getType() == Account.Type.INCOME && !under(a, all, "4300"), true);
        List<Line> costOfSales = lines(all, net, a -> a.getType() == Account.Type.EXPENSE && under(a, all, "5000"), false);
        List<Line> other = lines(all, net, a -> a.getType() == Account.Type.INCOME && under(a, all, "4300"), true);
        List<Line> expenses = lines(all, net, a -> a.getType() == Account.Type.EXPENSE && !under(a, all, "5000"), false);

        BigDecimal netRevenue = sum(revenue);
        BigDecimal cost = sum(costOfSales);
        BigDecimal gross = netRevenue.subtract(cost);
        BigDecimal otherTotal = sum(other);
        BigDecimal expenseTotal = sum(expenses);
        BigDecimal profit = gross.add(otherTotal).subtract(expenseTotal);

        return new FinancialStatementDto("PROFIT_AND_LOSS", from, to, branchName(branch), List.of(
                new Section("revenue", "Sales", revenue, netRevenue),
                new Section("cost", "Cost of sales", costOfSales, cost),
                new Section("other", "Other income", other, otherTotal),
                new Section("expenses", "Expenses", expenses, expenseTotal)),
                List.of(new Line(null, null, "Net sales", netRevenue),
                        new Line(null, null, "Gross profit", gross),
                        new Line(null, null, "Net profit", profit)), true);
    }

    /** Balance sheet on a date. Profit not yet closed into retained earnings shows under equity. */
    @Transactional(readOnly = true)
    public FinancialStatementDto balanceSheet(LocalDate asOf, Long branchId) {
        long branch = branch(branchId);
        Map<Long, BigDecimal> net = movement(LocalDate.of(1900, 1, 1), asOf, branch, false);
        Map<Long, Account> all = byId();

        List<Line> assets = lines(all, net, a -> a.getType() == Account.Type.ASSET, false);
        List<Line> liabilities = lines(all, net, a -> a.getType() == Account.Type.LIABILITY, true);
        List<Line> equity = new ArrayList<>(lines(all, net, a -> a.getType() == Account.Type.EQUITY, true));
        BigDecimal income = sum(lines(all, net, a -> a.getType() == Account.Type.INCOME, true));
        BigDecimal expense = sum(lines(all, net, a -> a.getType() == Account.Type.EXPENSE, false));
        BigDecimal unclosed = income.subtract(expense);
        if (unclosed.signum() != 0) equity.add(new Line(null, null, "Profit not yet closed into retained earnings", unclosed));

        BigDecimal totalAssets = sum(assets);
        BigDecimal totalLiabilities = sum(liabilities);
        BigDecimal totalEquity = sum(equity);
        BigDecimal claims = totalLiabilities.add(totalEquity);
        return new FinancialStatementDto("BALANCE_SHEET", null, asOf, branchName(branch), List.of(
                new Section("assets", "Assets", assets, totalAssets),
                new Section("liabilities", "Liabilities", liabilities, totalLiabilities),
                new Section("equity", "Owner's equity", equity, totalEquity)),
                List.of(new Line(null, null, "Total assets", totalAssets),
                        new Line(null, null, "Liabilities and equity", claims)),
                totalAssets.compareTo(claims) == 0);
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Debit minus credit per account between two dates (0 branch = all branches).
     * withoutYearEnd leaves out year-end closing entries (and their reversals), so a
     * closed year's profit and loss still shows its income and expenses.
     */
    private Map<Long, BigDecimal> movement(LocalDate from, LocalDate to, long branch, boolean withoutYearEnd) {
        Map<Long, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                select l.account_id, sum(l.debit) - sum(l.credit)
                from accounting.journal_lines l join accounting.journal_entries e on e.id = l.entry_id
                where l.entry_date between :from and :to and (:b = 0 or l.branch_id = :b)
                  and (not :nye or (e.source_type <> 'YEAR_END' and not exists (
                       select 1 from accounting.journal_entries o where o.id = e.reversal_of_id and o.source_type = 'YEAR_END')))
                group by l.account_id""",
                new MapSqlParameterSource("from", from).addValue("to", to).addValue("b", branch).addValue("nye", withoutYearEnd),
                rs -> {
                    out.put(rs.getLong(1), rs.getBigDecimal(2));
                });
        return out;
    }

    /**
     * Postable accounts matching the filter with a non-zero amount. creditPositive: show
     * credit balances as positive (income, liabilities, equity); debit balances then show
     * negative (e.g. Sales returns under Sales).
     */
    private static List<Line> lines(Map<Long, Account> all, Map<Long, BigDecimal> net, Predicate<Account> filter,
            boolean creditPositive) {
        return all.values().stream()
                .filter(a -> a.isPostable() && filter.test(a))
                .filter(a -> net.containsKey(a.getId()) && net.get(a.getId()).signum() != 0)
                .sorted((x, y) -> x.getCode().compareTo(y.getCode()))
                .map(a -> new Line(a.getId(), a.getCode(), a.getName(),
                        creditPositive ? net.get(a.getId()).negate() : net.get(a.getId())))
                .toList();
    }

    /** True when the account is, or sits anywhere below, the account with this code. */
    private static boolean under(Account a, Map<Long, Account> all, String code) {
        Account cur = a;
        for (int depth = 0; cur != null && depth < 20; depth++) {
            if (code.equals(cur.getCode())) return true;
            cur = cur.getParentId() == null ? null : all.get(cur.getParentId());
        }
        return false;
    }

    private static BigDecimal sum(List<Line> lines) {
        return lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Map<Long, Account> byId() {
        return accounts.findAllByOrderByCodeAsc().stream().collect(Collectors.toMap(Account::getId, Function.identity()));
    }

    /** The caller's branch, or another / all (0) only with branches.all. */
    private long branch(Long requested) {
        CurrentUser u = CurrentUserHolder.require();
        if (requested == null || requested == u.branchId()) return u.branchId();
        if (!u.hasPermission("branches.all")) {
            throw ApiException.forbidden("OTHER_BRANCH", "You can see reports of your own branch only.");
        }
        return requested;
    }

    private String branchName(long branch) {
        return branch == 0 ? "All branches" : branches.findById(branch).map(b -> b.getName()).orElse("");
    }
}
