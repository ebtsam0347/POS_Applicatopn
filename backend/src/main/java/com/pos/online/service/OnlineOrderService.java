package com.pos.online.service;

import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.core.service.SequenceService;
import com.pos.core.service.SettingsService;
import com.pos.inventory.service.StockService;
import com.pos.online.shopify.ShopifyGateway.Line;
import com.pos.online.shopify.ShopifyGateway.Order;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns Shopify orders into POS records. An OPEN order only reserves stock (the
 * stock push sends shelf stock less reservations). When Shopify marks it fulfilled
 * it becomes a sale: stock out at average cost and revenue posted to Courier COD
 * receivable or Payment gateway receivable. A cancelled open order just frees its
 * reservation; a fulfilled order that is cancelled or fully refunded (parcel refused
 * at the door, or returned) comes back into stock and its sale is turned around.
 * Each step runs in its own transaction, so one bad order never stops the others.
 */
@Service
@RequiredArgsConstructor
public class OnlineOrderService {

    public static final String DOC = "ONLINE_ORDER";

    private final NamedParameterJdbcTemplate jdbc;
    private final StockService stock;
    private final JournalService journal;
    private final AccountService accounts;
    private final SequenceService sequences;
    private final SettingsService settings;

    /** What happened to one order in this pull. */
    public enum Outcome { SKIPPED, NEW, UPDATED, FULFILLED, CANCELLED, RETURNED, UNCHANGED }

    /**
     * Saves or updates the order and records what Shopify says happened to it.
     * Returns the POS order id (null when skipped) and the step still to do.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Step record(Order o, Instant syncStartedAt) {
        Map<String, Object> row = find(o.id());
        if (row == null) {
            // Orders that ended before the sync was switched on were handled outside the POS.
            if (o.cancelledAt() != null || o.refunded()) return new Step(null, Outcome.SKIPPED, null);
            if (o.fulfilled() && (o.fulfilledAt() == null || o.fulfilledAt().isBefore(syncStartedAt))) {
                return new Step(null, Outcome.SKIPPED, null);
            }
            long id = insert(o);
            return new Step(id, Outcome.NEW, o.fulfilled() ? Action.FULFIL : null);
        }
        long id = ((Number) row.get("id")).longValue();
        String status = (String) row.get("status");
        jdbc.update("""
                update online.orders set financial_status = :fs, fulfillment_status = :ff, customer_name = :n, phone = :p,
                    city = :c, address = :a, shopify_updated_at = :u, updated_at = now() where id = :id""",
                new MapSqlParameterSource("fs", o.financialStatus()).addValue("ff", o.fulfillmentStatus())
                        .addValue("n", cut(o.customerName(), 120)).addValue("p", cut(o.phone(), 40)).addValue("c", cut(o.city(), 80))
                        .addValue("a", cut(o.address(), 300)).addValue("u", ts(o.updatedAt())).addValue("id", id));
        if ("OPEN".equals(status)) {
            if (o.cancelledAt() != null) {
                jdbc.update("update online.orders set status = 'CANCELLED', cancelled_at = :at, attention = null where id = :id",
                        new MapSqlParameterSource("at", ts(o.cancelledAt())).addValue("id", id));
                return new Step(id, Outcome.CANCELLED, null);
            }
            replaceLines(id, o); // an edited order changes what is reserved
            updateMoney(id, o);
            return new Step(id, Outcome.UPDATED, o.fulfilled() ? Action.FULFIL : null);
        }
        if ("FULFILLED".equals(status) && (o.cancelledAt() != null || o.refunded())) {
            return new Step(id, Outcome.UPDATED, Action.RETURN);
        }
        return new Step(id, Outcome.UNCHANGED, null);
    }

    public enum Action { FULFIL, RETURN }

    public record Step(Long orderId, Outcome outcome, Action next) {}

    /** The open order becomes a sale. Throws (and changes nothing) when stock or the month says no. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fulfil(long orderId, Instant fulfilledAt) {
        Map<String, Object> o = lock(orderId);
        if (!"OPEN".equals(o.get("status"))) return;
        long branch = ((Number) o.get("branch_id")).longValue();
        List<Map<String, Object>> lines = lines(orderId);
        String saleNo = sequences.nextForBranch("ONLINE_SALE", branch, "WEB");

        List<StockService.Change> changes = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            if (l.get("variant_id") != null && ((Number) l.get("qty")).intValue() > 0) {
                changes.add(new StockService.Change(((Number) l.get("variant_id")).longValue(), -((Number) l.get("qty")).intValue(), null));
            }
        }
        BigDecimal cost = BigDecimal.ZERO;
        for (StockService.Applied a : stock.apply(branch, changes, "SALE", DOC, orderId, saleNo)) {
            BigDecimal lineCost = a.value().negate();
            cost = cost.add(lineCost);
            jdbc.update("""
                    update online.order_lines set unit_cost = :uc, cost_total = :ct where order_id = :o and variant_id = :v""",
                    new MapSqlParameterSource("uc", a.unitCost()).addValue("ct", lineCost).addValue("o", orderId)
                            .addValue("v", a.variantId()));
        }

        Money m = money(o, lines);
        boolean cod = "COD".equals(o.get("payment_kind"));
        List<PostLine> post = new ArrayList<>();
        post.add(PostLine.debit(accounts.bySystemKey(cod ? "COD_RECEIVABLE" : "GATEWAY_RECEIVABLE").getId(), m.total));
        if (m.discount.signum() > 0) post.add(PostLine.debit(accounts.bySystemKey("DISCOUNT_ALLOWED").getId(), m.discount));
        post.add(PostLine.credit(accounts.bySystemKey("SALES").getId(), m.sales));
        if (m.shipping.signum() > 0) post.add(PostLine.credit(accounts.bySystemKey("SHIPPING_INCOME").getId(), m.shipping));
        if (cost.signum() > 0) {
            post.add(PostLine.debit(accounts.bySystemKey("COGS").getId(), cost));
            post.add(PostLine.credit(accounts.bySystemKey("INVENTORY").getId(), cost));
        }
        LocalDate date = fulfilledAt == null ? LocalDate.now() : LocalDate.ofInstant(fulfilledAt, ZoneId.systemDefault());
        JournalEntry e = journal.post(new JournalService.PostRequest(date, branch, "ONLINE_SALE", orderId, (String) o.get("order_name"),
                "Online order " + o.get("order_name") + " delivered" + (cod ? " (cash on delivery)" : " (paid online)"), post, null));
        jdbc.update("""
                update online.orders set status = 'FULFILLED', fulfilled_at = :at, sale_no = :no, sale_journal_id = :j,
                    cost_total = :c, updated_at = now(),
                    attention = case when exists (select 1 from online.order_lines l where l.order_id = :id and l.variant_id is null
                        and l.qty > 0) then 'Some items are not in the POS catalog; their stock was not reduced.' end
                where id = :id""",
                new MapSqlParameterSource("at", ts(fulfilledAt == null ? Instant.now() : fulfilledAt)).addValue("no", saleNo)
                        .addValue("j", e.getId()).addValue("c", cost).addValue("id", orderId));
    }

    /** A delivered order came back: stock in at its sale cost, the sale turned around. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void returnOrder(long orderId) {
        Map<String, Object> o = lock(orderId);
        if (!"FULFILLED".equals(o.get("status"))) return;
        long branch = ((Number) o.get("branch_id")).longValue();
        List<Map<String, Object>> lines = lines(orderId);
        List<StockService.Change> changes = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            if (l.get("variant_id") != null && ((Number) l.get("qty")).intValue() > 0) {
                BigDecimal unitCost = l.get("unit_cost") == null ? null : (BigDecimal) l.get("unit_cost");
                changes.add(new StockService.Change(((Number) l.get("variant_id")).longValue(), ((Number) l.get("qty")).intValue(), unitCost));
            }
        }
        stock.apply(branch, changes, "SALE_RETURN", DOC, orderId, o.get("sale_no") + "-R");

        Money m = money(o, lines);
        BigDecimal cost = (BigDecimal) o.get("cost_total");
        boolean cod = "COD".equals(o.get("payment_kind"));
        List<PostLine> post = new ArrayList<>();
        post.add(PostLine.debit(accounts.bySystemKey("SALES_RETURNS").getId(), m.sales));
        if (m.shipping.signum() > 0) post.add(PostLine.debit(accounts.bySystemKey("SHIPPING_INCOME").getId(), m.shipping));
        if (m.discount.signum() > 0) post.add(PostLine.credit(accounts.bySystemKey("DISCOUNT_ALLOWED").getId(), m.discount));
        post.add(PostLine.credit(accounts.bySystemKey(cod ? "COD_RECEIVABLE" : "GATEWAY_RECEIVABLE").getId(), m.total));
        if (cost != null && cost.signum() > 0) {
            post.add(PostLine.debit(accounts.bySystemKey("INVENTORY").getId(), cost));
            post.add(PostLine.credit(accounts.bySystemKey("COGS").getId(), cost));
        }
        JournalEntry e = journal.post(new JournalService.PostRequest(LocalDate.now(), branch, "ONLINE_RETURN", orderId,
                (String) o.get("order_name"), "Online order " + o.get("order_name") + " returned", post, null));
        jdbc.update("""
                update online.orders set status = 'RETURNED', returned_at = now(), return_journal_id = :j, attention = null,
                    updated_at = now() where id = :id""", new MapSqlParameterSource("j", e.getId()).addValue("id", orderId));
    }

    /** Remembers why a step failed, so the order shows on the screen and is tried again. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void flag(long orderId, String why) {
        jdbc.update("update online.orders set attention = :w, updated_at = now() where id = :id",
                new MapSqlParameterSource("w", cut(why, 300)).addValue("id", orderId));
    }

    /** Orders whose last step failed and Shopify says should move on. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> stuck() {
        return jdbc.queryForList("""
                select id, status, fulfillment_status, financial_status, cancelled_at, shopify_updated_at
                from online.orders where attention is not null
                  and ((status = 'OPEN' and fulfillment_status = 'FULFILLED')
                    or (status = 'FULFILLED' and (financial_status = 'REFUNDED' or cancelled_at is not null)))""",
                new MapSqlParameterSource());
    }

    // ------------------------------------------------------------------ helpers

    private long insert(Order o) {
        long branch = settings.getInt("online.branch-id", 1);
        Long id = jdbc.queryForObject("""
                insert into online.orders (shopify_order_id, order_name, branch_id, status, payment_kind, gateway,
                    financial_status, fulfillment_status, customer_name, phone, city, address, subtotal, discount, shipping,
                    total, placed_at, shopify_updated_at, created_at, updated_at)
                values (:sid, :name, :b, 'OPEN', :pk, :gw, :fs, :ff, :n, :p, :c, :a, 0, 0, 0, 0, :placed, :u, now(), now())
                returning id""",
                new MapSqlParameterSource("sid", o.id()).addValue("name", cut(o.name(), 30)).addValue("b", branch)
                        .addValue("pk", o.cod() ? "COD" : "PREPAID").addValue("gw", cut(o.gateway(), 120))
                        .addValue("fs", o.financialStatus()).addValue("ff", o.fulfillmentStatus())
                        .addValue("n", cut(o.customerName(), 120)).addValue("p", cut(o.phone(), 40)).addValue("c", cut(o.city(), 80))
                        .addValue("a", cut(o.address(), 300)).addValue("placed", ts(o.createdAt())).addValue("u", ts(o.updatedAt())),
                Long.class);
        replaceLines(id, o);
        updateMoney(id, o);
        return id;
    }

    private void replaceLines(long orderId, Order o) {
        jdbc.update("delete from online.order_lines where order_id = :o", new MapSqlParameterSource("o", orderId));
        List<String> unknown = new ArrayList<>();
        for (Line l : o.lines()) {
            Long variant = matchVariant(l);
            if (variant == null && l.qty() > 0) unknown.add(l.sku() == null || l.sku().isBlank() ? l.title() : l.sku());
            jdbc.update("""
                    insert into online.order_lines (order_id, shopify_line_id, variant_id, sku, title, qty, unit_price, discount)
                    values (:o, :lid, :v, :sku, :t, :q, :p, :d)""",
                    new MapSqlParameterSource("o", orderId).addValue("lid", l.id()).addValue("v", variant)
                            .addValue("sku", cut(l.sku(), 60)).addValue("t", cut(l.title() == null ? "Item" : l.title(), 255))
                            .addValue("q", Math.max(l.qty(), 0)).addValue("p", l.unitPrice()).addValue("d", l.discount()));
        }
        jdbc.update("update online.orders set attention = :w where id = :id", new MapSqlParameterSource("id", orderId)
                .addValue("w", unknown.isEmpty() ? null : cut("Not in the POS catalog: " + String.join(", ", unknown), 300)));
    }

    private void updateMoney(long orderId, Order o) {
        BigDecimal gross = o.lines().stream().map(l -> l.unitPrice().multiply(BigDecimal.valueOf(Math.max(l.qty(), 0))))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        jdbc.update("update online.orders set subtotal = :s, discount = :d, shipping = :sh, total = :t where id = :id",
                new MapSqlParameterSource("s", gross).addValue("d", o.discount()).addValue("sh", o.shipping())
                        .addValue("t", o.total()).addValue("id", orderId));
    }

    /** By Shopify variant id first, then by SKU (= POS SKU or barcode). */
    private Long matchVariant(Line l) {
        if (l.variantId() != null) {
            List<Long> v = jdbc.queryForList("select id from catalog.variants where shopify_variant_id = :s",
                    new MapSqlParameterSource("s", l.variantId()), Long.class);
            if (!v.isEmpty()) return v.get(0);
        }
        if (l.sku() != null && !l.sku().isBlank()) {
            List<Long> v = jdbc.queryForList("select id from catalog.variants where upper(sku) = upper(:s) or barcode = :s",
                    new MapSqlParameterSource("s", l.sku().trim()), Long.class);
            if (v.size() == 1) return v.get(0);
        }
        return null;
    }

    /**
     * Sales = the lines at full price; discount and shipping as Shopify gave them; any
     * gap to the order total (tax, rounding) is folded into sales so the entry balances.
     */
    private Money money(Map<String, Object> o, List<Map<String, Object>> lines) {
        BigDecimal sales = (BigDecimal) o.get("subtotal");
        BigDecimal discount = (BigDecimal) o.get("discount");
        BigDecimal shipping = (BigDecimal) o.get("shipping");
        BigDecimal total = (BigDecimal) o.get("total");
        BigDecimal gap = total.subtract(sales.subtract(discount).add(shipping));
        if (gap.signum() != 0) sales = sales.add(gap);
        if (sales.signum() < 0) {
            discount = discount.add(sales.negate());
            sales = BigDecimal.ZERO;
        }
        return new Money(sales, discount, shipping, total);
    }

    private record Money(BigDecimal sales, BigDecimal discount, BigDecimal shipping, BigDecimal total) {}

    private Map<String, Object> find(String shopifyId) {
        List<Map<String, Object>> r = jdbc.queryForList("select id, status from online.orders where shopify_order_id = :s for update",
                new MapSqlParameterSource("s", shopifyId));
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, Object> lock(long id) {
        return jdbc.queryForMap("select * from online.orders where id = :id for update", new MapSqlParameterSource("id", id));
    }

    private List<Map<String, Object>> lines(long orderId) {
        return jdbc.queryForList("select * from online.order_lines where order_id = :o order by id",
                new MapSqlParameterSource("o", orderId));
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.valueOf(LocalDateTime.ofInstant(i, ZoneId.systemDefault()));
    }

    private static String cut(String s, int n) {
        return s == null ? null : s.length() > n ? s.substring(0, n) : s;
    }
}
