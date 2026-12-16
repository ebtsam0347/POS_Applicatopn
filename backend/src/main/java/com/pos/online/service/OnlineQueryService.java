package com.pos.online.service;

import com.pos.catalog.shopify.ShopifyProperties;
import com.pos.common.error.ApiException;
import com.pos.core.service.SettingsService;
import com.pos.online.dto.OnlineDtos.Counts;
import com.pos.online.dto.OnlineDtos.OrderDetail;
import com.pos.online.dto.OnlineDtos.OrderLine;
import com.pos.online.dto.OnlineDtos.OrderSummary;
import com.pos.online.dto.OnlineDtos.OrdersPage;
import com.pos.online.dto.OnlineDtos.Run;
import com.pos.online.dto.OnlineDtos.SyncStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OnlineQueryService {

    private static final String SUMMARY = """
            select o.id, o.order_name, o.status, o.payment_kind, o.customer_name, o.city, o.total,
                   (select coalesce(sum(qty), 0) from online.order_lines l where l.order_id = o.id) as pieces,
                   o.placed_at, o.fulfilled_at, o.sale_no, o.attention
            from online.orders o""";

    private final NamedParameterJdbcTemplate jdbc;
    private final ShopifyProperties props;
    private final SettingsService settings;

    @Transactional(readOnly = true)
    public SyncStatus status() {
        MapSqlParameterSource p = new MapSqlParameterSource();
        List<Run> recent = jdbc.query("select * from online.sync_runs order by id desc limit 30", p, (rs, i) -> run(rs));
        return new SyncStatus(props.configured(), props.shopDomain() == null ? null : props.shopDomain().trim(),
                settings.getBoolean("online.sync-enabled", false), setting("online.location-id"),
                settings.getInt("online.branch-id", 1),
                count("select count(*) from catalog.variants where shopify_variant_id is not null"),
                count("select count(*) from online.pushed_stock"),
                count("select count(*) from online.orders where status = 'OPEN'"),
                count("select count(*) from online.orders where attention is not null and status in ('OPEN', 'FULFILLED')"),
                recent.stream().filter(r -> r.kind().equals("STOCK")).findFirst().orElse(null),
                recent.stream().filter(r -> r.kind().equals("ORDERS")).findFirst().orElse(null), recent);
    }

    @Transactional(readOnly = true)
    public OrdersPage orders(String status, String q, int page, int size) {
        size = Math.min(Math.max(size, 1), 100);
        StringBuilder where = new StringBuilder(" where 1 = 1");
        MapSqlParameterSource p = new MapSqlParameterSource("lim", size).addValue("off", Math.max(page, 0) * size);
        if ("ATTENTION".equals(status)) {
            where.append(" and o.attention is not null and o.status in ('OPEN', 'FULFILLED')");
        } else if (status != null && !status.isBlank()) {
            where.append(" and o.status = :st");
            p.addValue("st", status);
        }
        if (q != null && !q.isBlank()) {
            where.append(" and (o.order_name ilike :q or o.customer_name ilike :q or o.phone ilike :q or o.city ilike :q)");
            p.addValue("q", "%" + q.trim() + "%");
        }
        List<OrderSummary> items = jdbc.query(SUMMARY + where + " order by o.placed_at desc, o.id desc limit :lim offset :off",
                p, (rs, i) -> summary(rs));
        long total = jdbc.queryForObject("select count(*) from online.orders o" + where, p, Long.class);
        Map<String, Object> c = jdbc.queryForMap("""
                select count(*) filter (where status = 'OPEN') as open, count(*) filter (where status = 'FULFILLED') as fulfilled,
                       count(*) filter (where status = 'CANCELLED') as cancelled, count(*) filter (where status = 'RETURNED') as returned,
                       count(*) filter (where attention is not null and status in ('OPEN', 'FULFILLED')) as attention
                from online.orders""", new MapSqlParameterSource());
        return new OrdersPage(items, total, new Counts(n(c.get("open")), n(c.get("fulfilled")), n(c.get("cancelled")),
                n(c.get("returned")), n(c.get("attention"))));
    }

    @Transactional(readOnly = true)
    public OrderDetail order(long id) {
        MapSqlParameterSource p = new MapSqlParameterSource("id", id);
        List<OrderSummary> s = jdbc.query(SUMMARY + " where o.id = :id", p, (rs, i) -> summary(rs));
        if (s.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "Online order not found.");
        Map<String, Object> o = jdbc.queryForMap("""
                select o.*, (select entry_no from accounting.journal_entries where id = o.sale_journal_id) as sale_entry,
                       (select entry_no from accounting.journal_entries where id = o.return_journal_id) as return_entry
                from online.orders o where o.id = :id""", p);
        List<OrderLine> lines = jdbc.query("select * from online.order_lines where order_id = :id order by id", p,
                (rs, i) -> new OrderLine(rs.getLong("id"), (Long) rs.getObject("variant_id", Long.class), rs.getString("sku"),
                        rs.getString("title"), rs.getInt("qty"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("discount"),
                        rs.getBigDecimal("cost_total")));
        return new OrderDetail(s.get(0), (String) o.get("gateway"), (String) o.get("phone"), (String) o.get("address"),
                (String) o.get("financial_status"), (String) o.get("fulfillment_status"), (java.math.BigDecimal) o.get("subtotal"),
                (java.math.BigDecimal) o.get("discount"), (java.math.BigDecimal) o.get("shipping"),
                (java.math.BigDecimal) o.get("cost_total"), ldt(o.get("cancelled_at")), ldt(o.get("returned_at")),
                (String) o.get("sale_entry"), (String) o.get("return_entry"), lines);
    }

    private static OrderSummary summary(ResultSet rs) throws SQLException {
        return new OrderSummary(rs.getLong("id"), rs.getString("order_name"), rs.getString("status"), rs.getString("payment_kind"),
                rs.getString("customer_name"), rs.getString("city"), rs.getBigDecimal("total"), rs.getInt("pieces"),
                ldt(rs.getTimestamp("placed_at")), ldt(rs.getTimestamp("fulfilled_at")), rs.getString("sale_no"),
                rs.getString("attention"));
    }

    private static Run run(ResultSet rs) throws SQLException {
        return new Run(rs.getLong("id"), rs.getString("kind"), ldt(rs.getTimestamp("started_at")),
                ldt(rs.getTimestamp("finished_at")), rs.getBoolean("ok"), rs.getInt("changed"), rs.getString("message"));
    }

    private static LocalDateTime ldt(Object t) {
        return t == null ? null : ((Timestamp) t).toLocalDateTime();
    }

    private long count(String sql) {
        Long v = jdbc.queryForObject(sql, new MapSqlParameterSource(), Long.class);
        return v == null ? 0 : v;
    }

    private static long n(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }

    private String setting(String key) {
        List<String> v = jdbc.queryForList("select value from core.settings where key = :k", new MapSqlParameterSource("k", key), String.class);
        return v.isEmpty() || v.get(0) == null ? "" : v.get(0);
    }
}
