package com.pos.reports.service;

import com.pos.common.security.CurrentUserHolder;
import com.pos.core.repository.BranchRepository;
import com.pos.reports.dto.CustomerOwingDto;
import com.pos.reports.dto.StockReportDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stock value, slow movers and who owes the shop. */
@Service
@RequiredArgsConstructor
public class StockReportService {

    private final NamedParameterJdbcTemplate jdbc;
    private final BranchRepository branches;

    @Transactional(readOnly = true)
    public StockReportDto stock(int slowDays) {
        long branch = CurrentUserHolder.require().branchId();
        int days = Math.min(Math.max(slowDays, 7), 730);
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch).addValue("since", LocalDate.now().minusDays(days));
        List<StockReportDto.Category> byCategory = jdbc.query("""
                select coalesce(c.name, 'No category'), sum(s.qty), round(sum(s.qty * s.avg_cost), 2), sum(s.qty * v.price)
                from inventory.stock_levels s
                join catalog.variants v on v.id = s.variant_id
                join catalog.products p on p.id = v.product_id
                left join catalog.categories c on c.id = p.category_id
                where s.branch_id = :b and s.qty > 0
                group by 1 order by 3 desc""", p,
                (rs, i) -> new StockReportDto.Category(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));
        List<StockReportDto.SlowItem> slow = jdbc.query("""
                with last_sale as (
                    select l.variant_id, max(i.invoice_date) as last_sold
                    from sales.invoice_lines l join sales.invoices i on i.id = l.invoice_id
                    where i.branch_id = :b and i.status = 'POSTED' group by l.variant_id)
                select v.id, v.sku, p.name, v.colour, v.size, s.qty, round(s.qty * s.avg_cost, 2) as value, ls.last_sold
                from inventory.stock_levels s
                join catalog.variants v on v.id = s.variant_id
                join catalog.products p on p.id = v.product_id
                left join last_sale ls on ls.variant_id = s.variant_id
                where s.branch_id = :b and s.qty > 0 and (ls.last_sold is null or ls.last_sold < :since)
                order by value desc limit 200""", p, (rs, i) -> {
            String options = String.join(" / ", java.util.stream.Stream.of(rs.getString(4), rs.getString(5))
                    .filter(x -> x != null && !x.isBlank()).toList());
            java.sql.Date last = rs.getDate(8);
            return new StockReportDto.SlowItem(rs.getLong(1), rs.getString(2),
                    options.isEmpty() ? rs.getString(3) : rs.getString(3) + " — " + options, rs.getInt(6),
                    rs.getBigDecimal(7), last == null ? null : last.toLocalDate());
        });
        BigDecimal total = byCategory.stream().map(StockReportDto.Category::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        int pieces = byCategory.stream().mapToInt(StockReportDto.Category::pieces).sum();
        return new StockReportDto(branches.findById(branch).map(b -> b.getName()).orElse(""), total, pieces, byCategory,
                days, slow);
    }

    /** Customers who owe on account, biggest first (all branches: an account is the customer's, not the shop's). */
    @Transactional(readOnly = true)
    public List<CustomerOwingDto> customersOwing() {
        return jdbc.query("""
                with bal as (
                    select l.party_id as customer_id, sum(l.debit) - sum(l.credit) as owes
                    from accounting.journal_lines l
                    join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_RECEIVABLE'
                    where l.party_type = 'CUSTOMER' group by l.party_id)
                select c.id, c.name, c.phone, b.owes, c.credit_limit,
                       (select max(i.invoice_date) from sales.invoices i where i.customer_id = c.id and i.status = 'POSTED'),
                       (select max(r.received_at)::date from sales.customer_receipts r where r.customer_id = c.id)
                from bal b join party.customers c on c.id = b.customer_id
                where b.owes <> 0 order by b.owes desc""", new MapSqlParameterSource(), (rs, i) -> {
            java.sql.Date lb = rs.getDate(6);
            java.sql.Date lp = rs.getDate(7);
            return new CustomerOwingDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                    rs.getBigDecimal(5), lb == null ? null : lb.toLocalDate(), lp == null ? null : lp.toLocalDate());
        });
    }
}
