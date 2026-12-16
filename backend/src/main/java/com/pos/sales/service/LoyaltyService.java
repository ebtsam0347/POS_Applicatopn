package com.pos.sales.service;

import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loyalty points (setting loyalty.*): a customer earns points-per-100 points for
 * every Rs 100 of a bill's total and can spend them later at point-value rupees each
 * (at least min-redeem at a time) as a bill discount. A return takes back the points
 * its share of the bill earned; a void takes back all of them and gives back what was spent.
 */
@Service
@RequiredArgsConstructor
public class LoyaltyService {

    private final NamedParameterJdbcTemplate jdbc;
    private final SettingsService settings;
    private final AuditService audit;

    public record Rules(boolean enabled, int pointsPer100, int pointValue, int minRedeem) {}

    public record Entry(long id, int points, String kind, String invoiceNo, String returnNo, String note,
            LocalDateTime createdAt, String createdBy) {}

    public record Account(long customerId, int balance, BigDecimal worth, List<Entry> history) {}

    public Rules rules() {
        return new Rules(settings.getBoolean("loyalty.enabled", false), settings.getInt("loyalty.points-per-100", 1),
                settings.getInt("loyalty.point-value", 1), settings.getInt("loyalty.min-redeem", 100));
    }

    @Transactional(readOnly = true)
    public int balance(long customerId) {
        Integer b = jdbc.queryForObject("select coalesce(sum(points), 0) from party.loyalty_entries where customer_id = :c",
                new MapSqlParameterSource("c", customerId), Integer.class);
        return b == null ? 0 : b;
    }

    @Transactional(readOnly = true)
    public Account account(long customerId) {
        List<Entry> h = jdbc.query("""
                select e.id, e.points, e.kind, i.invoice_no, r.return_no, e.note, e.created_at, e.created_by
                from party.loyalty_entries e
                left join sales.invoices i on i.id = e.invoice_id
                left join sales.returns r on r.id = e.return_id
                where e.customer_id = :c order by e.id desc limit 100""", new MapSqlParameterSource("c", customerId),
                (rs, i) -> new Entry(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getTimestamp(7).toLocalDateTime(), rs.getString(8)));
        int b = balance(customerId);
        return new Account(customerId, b, BigDecimal.valueOf((long) Math.max(b, 0) * rules().pointValue()), h);
    }

    /**
     * Checks a redemption at the till and returns its rupee value. Locks the customer
     * row so two tills can't spend the same points.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal redeemValue(Long customerId, int points) {
        if (points <= 0) return BigDecimal.ZERO;
        Rules r = rules();
        if (!r.enabled()) throw ApiException.unprocessable("LOYALTY_OFF", "Loyalty points are switched off.");
        if (customerId == null) throw ApiException.badRequest("CUSTOMER_REQUIRED", "Pick the customer whose points to use.");
        jdbc.queryForList("select id from party.customers where id = :c for update", new MapSqlParameterSource("c", customerId));
        if (points < r.minRedeem()) {
            throw ApiException.unprocessable("LOYALTY_MIN", "At least " + r.minRedeem() + " points can be used at a time.");
        }
        int balance = balance(customerId);
        if (points > balance) {
            throw ApiException.unprocessable("LOYALTY_BALANCE", "The customer has only " + balance + " points.");
        }
        return BigDecimal.valueOf((long) points * r.pointValue()).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** After a sale: the points spent, then the points earned on the total. Returns the points earned. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int recordSale(long invoiceId, Long customerId, BigDecimal total, int redeemed) {
        if (customerId == null) return 0;
        if (redeemed > 0) insert(customerId, -redeemed, "REDEEM", invoiceId, null, null);
        Rules r = rules();
        if (!r.enabled()) return 0;
        int earned = total.multiply(BigDecimal.valueOf(r.pointsPer100()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR).intValue();
        if (earned > 0) insert(customerId, earned, "EARN", invoiceId, null, null);
        return earned;
    }

    /** A return takes back the points earned on the part of the bill that came back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordReturn(long invoiceId, Long customerId, BigDecimal invoiceTotal, BigDecimal refunded, long returnId) {
        if (customerId == null || invoiceTotal.signum() <= 0) return;
        Map<String, Object> s = jdbc.queryForMap("""
                select coalesce(sum(points) filter (where kind = 'EARN'), 0) as earned,
                       coalesce(-sum(points) filter (where kind = 'RETURN'), 0) as taken
                from party.loyalty_entries where invoice_id = :i""", new MapSqlParameterSource("i", invoiceId));
        int earned = ((Number) s.get("earned")).intValue();
        int taken = ((Number) s.get("taken")).intValue();
        if (earned <= 0) return;
        BigDecimal returnedSoFar = jdbc.queryForObject("select coalesce(sum(total), 0) from sales.returns where invoice_id = :i",
                new MapSqlParameterSource("i", invoiceId), BigDecimal.class);
        // Points due back for everything returned so far, less what was already taken back.
        int due = returnedSoFar.min(invoiceTotal).multiply(BigDecimal.valueOf(earned))
                .divide(invoiceTotal, 0, RoundingMode.HALF_UP).intValue();
        int back = Math.min(due, earned) - taken;
        if (back > 0) insert(customerId, -back, "RETURN", invoiceId, returnId, null);
    }

    /** A void undoes everything the bill did to the points. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordVoid(long invoiceId, Long customerId) {
        if (customerId == null) return;
        Integer net = jdbc.queryForObject("select coalesce(sum(points), 0) from party.loyalty_entries where invoice_id = :i",
                new MapSqlParameterSource("i", invoiceId), Integer.class);
        if (net != null && net != 0) insert(customerId, -net, "VOID", invoiceId, null, null);
    }

    @Transactional
    public Account adjust(long customerId, int points, String note) {
        if (points == 0) throw ApiException.badRequest("ZERO_POINTS", "Give a number of points to add or take off.");
        if (jdbc.queryForList("select id from party.customers where id = :c for update",
                new MapSqlParameterSource("c", customerId)).isEmpty()) {
            throw ApiException.notFound("CUSTOMER_NOT_FOUND", "Customer not found.");
        }
        insert(customerId, points, "ADJUST", null, null, note);
        audit.record("loyalty.adjusted", "customer", customerId, note, Map.of("points", points));
        return account(customerId);
    }

    private void insert(long customerId, int points, String kind, Long invoiceId, Long returnId, String note) {
        jdbc.update("""
                insert into party.loyalty_entries (customer_id, points, kind, invoice_id, return_id, note, created_at, created_by)
                values (:c, :p, :k, :i, :r, :n, :at, :by)""",
                new MapSqlParameterSource("c", customerId).addValue("p", points).addValue("k", kind).addValue("i", invoiceId)
                        .addValue("r", returnId).addValue("n", note)
                        .addValue("at", Timestamp.valueOf(LocalDateTime.now())).addValue("by", CurrentUserHolder.actor()));
    }
}
