package com.pos.reports.service;

import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.repository.BranchRepository;
import com.pos.reports.dto.SalesReportDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sales report straight from bills and returns; nothing is stored. */
@Service
@RequiredArgsConstructor
public class SalesReportService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final NamedParameterJdbcTemplate jdbc;
    private final BranchRepository branches;

    @Transactional(readOnly = true)
    public SalesReportDto report(LocalDate from, LocalDate to, int topN) {
        if (from.isAfter(to)) throw ApiException.badRequest("BAD_RANGE", "The start date is after the end date.");
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw ApiException.badRequest("RANGE_TOO_LONG", "Pick at most one year at a time.");
        }
        long branch = CurrentUserHolder.require().branchId();
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch).addValue("from", from).addValue("to", to)
                .addValue("top", Math.min(Math.max(topN, 1), 100));

        // ---- totals
        Map<String, Object> s = jdbc.queryForMap("""
                select count(*) filter (where status = 'POSTED') as bills,
                       coalesce(sum(gross) filter (where status = 'POSTED'), 0) as gross,
                       coalesce(sum(discount) filter (where status = 'POSTED'), 0) as discount,
                       coalesce(sum(total) filter (where status = 'POSTED'), 0) as billed,
                       coalesce(sum(cost_total) filter (where status = 'POSTED'), 0) as cost,
                       count(*) filter (where status = 'VOIDED') as voided,
                       coalesce(sum(total) filter (where status = 'VOIDED'), 0) as voided_total,
                       (select coalesce(sum(l.qty), 0) from sales.invoice_lines l join sales.invoices i2 on i2.id = l.invoice_id
                         where i2.branch_id = :b and i2.status = 'POSTED' and i2.invoice_date between :from and :to) as pieces
                from sales.invoices where branch_id = :b and invoice_date between :from and :to""", p);
        Map<String, Object> r = jdbc.queryForMap("""
                select count(*) as returns, coalesce(sum(total), 0) as total, coalesce(sum(cost_total), 0) as cost
                from sales.returns where branch_id = :b and return_date between :from and :to""", p);
        int bills = num(s.get("bills")).intValue();
        BigDecimal billed = dec(s.get("billed"));
        BigDecimal returnsTotal = dec(r.get("total"));
        BigDecimal net = billed.subtract(returnsTotal);
        BigDecimal cost = dec(s.get("cost")).subtract(dec(r.get("cost")));
        BigDecimal profit = net.subtract(cost);
        SalesReportDto.Totals totals = new SalesReportDto.Totals(bills, num(s.get("pieces")).intValue(), dec(s.get("gross")),
                dec(s.get("discount")), billed, num(r.get("returns")).intValue(), returnsTotal, net, cost, profit,
                percent(profit, net), bills == 0 ? Money.ZERO : billed.divide(BigDecimal.valueOf(bills), 2, RoundingMode.HALF_UP),
                num(s.get("voided")).intValue(), dec(s.get("voided_total")));

        // ---- by day (every day of the range, zero days included, so a chart has no gaps)
        Map<LocalDate, BigDecimal[]> days = new HashMap<>();
        Map<LocalDate, Integer> dayBills = new HashMap<>();
        jdbc.query("""
                select invoice_date, count(*), sum(total), sum(total) - sum(cost_total)
                from sales.invoices where branch_id = :b and status = 'POSTED' and invoice_date between :from and :to
                group by invoice_date""", p, rs -> {
            LocalDate d = rs.getDate(1).toLocalDate();
            dayBills.put(d, rs.getInt(2));
            days.put(d, new BigDecimal[] {rs.getBigDecimal(3), rs.getBigDecimal(4)});
        });
        jdbc.query("""
                select return_date, sum(total), sum(total) - sum(cost_total)
                from sales.returns where branch_id = :b and return_date between :from and :to group by return_date""", p, rs -> {
            BigDecimal[] v = days.computeIfAbsent(rs.getDate(1).toLocalDate(), k -> new BigDecimal[] {Money.ZERO, Money.ZERO});
            v[0] = v[0].subtract(rs.getBigDecimal(2));
            v[1] = v[1].subtract(rs.getBigDecimal(3));
        });
        Map<LocalDate, BigDecimal> onlineDays = new HashMap<>();
        jdbc.query("""
                select d, sum(v) from (
                    select fulfilled_at::date as d, total - shipping as v from online.orders
                    where branch_id = :b and status in ('FULFILLED', 'RETURNED') and fulfilled_at::date between :from and :to
                    union all
                    select returned_at::date, -(total - shipping) from online.orders
                    where branch_id = :b and status = 'RETURNED' and returned_at::date between :from and :to) x
                group by d""", p, rs -> {
            onlineDays.put(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2));
        });
        List<SalesReportDto.Day> daily = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            BigDecimal[] v = days.getOrDefault(d, new BigDecimal[] {Money.ZERO, Money.ZERO});
            daily.add(new SalesReportDto.Day(d, dayBills.getOrDefault(d, 0), v[0], v[1], onlineDays.getOrDefault(d, Money.ZERO)));
        }

        // ---- by payment method
        List<SalesReportDto.Method> byMethod = jdbc.query("""
                select m.code, m.name, sum(ip.amount)
                from sales.invoice_payments ip
                join sales.invoices i on i.id = ip.invoice_id
                join accounting.payment_methods m on m.id = ip.payment_method_id
                where i.branch_id = :b and i.status = 'POSTED' and i.invoice_date between :from and :to
                group by m.code, m.name, m.sort_order order by m.sort_order""", p,
                (rs, i) -> new SalesReportDto.Method(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)));

        // ---- by hour of day
        Map<Integer, SalesReportDto.Hour> hours = new HashMap<>();
        jdbc.query("""
                select extract(hour from sold_at)::int, count(*), sum(total)
                from sales.invoices where branch_id = :b and status = 'POSTED' and invoice_date between :from and :to
                group by 1""", p, rs -> {
            hours.put(rs.getInt(1), new SalesReportDto.Hour(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3)));
        });
        List<SalesReportDto.Hour> byHour = new ArrayList<>();
        for (int h = 0; h < 24; h++) byHour.add(hours.getOrDefault(h, new SalesReportDto.Hour(h, 0, Money.ZERO)));

        // ---- items: sold less returned
        String itemNet = """
                with sold as (
                    select l.variant_id, sum(l.qty) as qty, sum(l.line_total) as net, sum(l.cost_total) as cost
                    from sales.invoice_lines l join sales.invoices i on i.id = l.invoice_id
                    where i.branch_id = :b and i.status = 'POSTED' and i.invoice_date between :from and :to
                    group by l.variant_id),
                back as (
                    select rl.variant_id, sum(rl.qty) as qty, sum(rl.line_total) as net, sum(rl.cost_total) as cost
                    from sales.return_lines rl join sales.returns r on r.id = rl.return_id
                    where r.branch_id = :b and r.return_date between :from and :to
                    group by rl.variant_id),
                item as (
                    select coalesce(s.variant_id, b.variant_id) as variant_id,
                           coalesce(s.qty, 0) as qty_sold, coalesce(b.qty, 0) as qty_back,
                           coalesce(s.net, 0) - coalesce(b.net, 0) as net,
                           coalesce(s.net, 0) - coalesce(b.net, 0) - coalesce(s.cost, 0) + coalesce(b.cost, 0) as profit
                    from sold s full join back b on b.variant_id = s.variant_id)
                """;
        List<SalesReportDto.Item> topItems = jdbc.query(itemNet + """
                select it.variant_id, v.sku, p.name, v.colour, v.size, it.qty_sold, it.qty_back, it.net, it.profit
                from item it join catalog.variants v on v.id = it.variant_id join catalog.products p on p.id = v.product_id
                order by it.net desc, it.qty_sold desc limit :top""", p, (rs, i) -> {
            String options = String.join(" / ", java.util.stream.Stream.of(rs.getString(4), rs.getString(5))
                    .filter(x -> x != null && !x.isBlank()).toList());
            return new SalesReportDto.Item(rs.getLong(1), rs.getString(2),
                    options.isEmpty() ? rs.getString(3) : rs.getString(3) + " — " + options, rs.getInt(6), rs.getInt(7),
                    rs.getBigDecimal(8), rs.getBigDecimal(9));
        });
        List<SalesReportDto.Category> byCategory = jdbc.query(itemNet + """
                select coalesce(c.name, 'No category'), sum(it.qty_sold - it.qty_back), sum(it.net), sum(it.profit)
                from item it join catalog.variants v on v.id = it.variant_id join catalog.products p on p.id = v.product_id
                left join catalog.categories c on c.id = p.category_id
                group by 1 order by 3 desc""", p,
                (rs, i) -> new SalesReportDto.Category(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));

        // ---- salesmen
        List<SalesReportDto.Salesman> bySalesman = jdbc.query("""
                select s.id, s.name, count(*), sum(i.total), sum(i.commission)
                from sales.invoices i join party.salesmen s on s.id = i.salesman_id
                where i.branch_id = :b and i.status = 'POSTED' and i.invoice_date between :from and :to
                group by s.id, s.name order by 4 desc""", p,
                (rs, i) -> new SalesReportDto.Salesman(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5)));

        // ---- cashiers
        List<SalesReportDto.Cashier> byCashier = jdbc.query("""
                with b as (
                    select cashier, count(*) filter (where status = 'POSTED') as bills,
                           coalesce(sum(total) filter (where status = 'POSTED'), 0) as sales,
                           count(*) filter (where status = 'VOIDED') as voided
                    from sales.invoices where branch_id = :b and invoice_date between :from and :to group by cashier),
                r as (
                    select cashier, count(*) as returns, sum(total) as total
                    from sales.returns where branch_id = :b and return_date between :from and :to group by cashier),
                d as (
                    select u.username, sum(s.difference) as diff
                    from sales.shifts s join auth.users u on u.id = s.user_id
                    where s.branch_id = :b and s.status = 'CLOSED' and s.closed_at::date between :from and :to
                    group by u.username)
                select coalesce(b.cashier, r.cashier, d.username) as username, u.full_name,
                       coalesce(b.bills, 0), coalesce(b.sales, 0), coalesce(b.voided, 0),
                       coalesce(r.returns, 0), coalesce(r.total, 0), coalesce(d.diff, 0)
                from b full join r on r.cashier = b.cashier
                full join d on d.username = coalesce(b.cashier, r.cashier)
                left join auth.users u on u.username = coalesce(b.cashier, r.cashier, d.username)
                order by 4 desc""", p,
                (rs, i) -> new SalesReportDto.Cashier(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getBigDecimal(4),
                        rs.getInt(5), rs.getInt(6), rs.getBigDecimal(7), rs.getBigDecimal(8)));

        SalesReportDto.Online online = online(p);
        List<SalesReportDto.Channel> channels = List.of(
                new SalesReportDto.Channel("Shop", bills, net, profit),
                new SalesReportDto.Channel("Online", online.delivered(), online.netSales(), online.grossProfit()));

        String branchName = branches.findById(branch).map(x -> x.getName()).orElse("");
        return new SalesReportDto(from, to, branchName, totals, daily, byMethod, byHour, topItems, byCategory, bySalesman,
                byCashier, online, channels);
    }

    private SalesReportDto.Online online(MapSqlParameterSource p) {
        Map<String, Object> d = jdbc.queryForMap("""
                select count(*) as n, coalesce(sum(total - shipping), 0) as net, coalesce(sum(shipping), 0) as ship,
                       coalesce(sum(cost_total), 0) as cost, coalesce(sum(lq.qty), 0) as pieces
                from online.orders o
                left join (select order_id, sum(qty) as qty from online.order_lines group by order_id) lq on lq.order_id = o.id
                where branch_id = :b and status in ('FULFILLED', 'RETURNED') and fulfilled_at::date between :from and :to""", p);
        Map<String, Object> r = jdbc.queryForMap("""
                select count(*) as n, coalesce(sum(total - shipping), 0) as net, coalesce(sum(cost_total), 0) as cost
                from online.orders where branch_id = :b and status = 'RETURNED' and returned_at::date between :from and :to""", p);
        Map<String, Object> now = jdbc.queryForMap("""
                select count(*) filter (where status = 'OPEN') as open,
                       coalesce(sum(total) filter (where status = 'FULFILLED' and settlement_id is null and payment_kind = 'COD'), 0) as cod,
                       coalesce(sum(total) filter (where status = 'FULFILLED' and settlement_id is null and payment_kind = 'PREPAID'), 0) as gw
                from online.orders where branch_id = :b""", p);
        BigDecimal net = dec(d.get("net")).subtract(dec(r.get("net")));
        BigDecimal cost = dec(d.get("cost")).subtract(dec(r.get("cost")));
        return new SalesReportDto.Online(num(d.get("n")).intValue(), num(d.get("pieces")).intValue(), net, dec(d.get("ship")),
                num(r.get("n")).intValue(), dec(r.get("net")), cost, net.subtract(cost), num(now.get("open")).intValue(),
                dec(now.get("cod")), dec(now.get("gw")));
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO
                : part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }

    private static Number num(Object o) {
        return o == null ? 0 : (Number) o;
    }

    private static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO : (BigDecimal) o;
    }
}
