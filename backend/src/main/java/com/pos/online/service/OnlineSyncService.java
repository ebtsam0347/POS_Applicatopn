package com.pos.online.service;

import com.pos.common.error.ApiException;
import com.pos.core.service.SettingsService;
import com.pos.online.shopify.ShopifyGateway;
import com.pos.online.shopify.ShopifyGateway.Order;
import com.pos.online.shopify.ShopifyGateway.StockQty;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The two sync jobs. Stock push: for every variant linked to Shopify, the online
 * branch's shelf stock less what open online orders hold is sent to the chosen
 * Shopify location, but only when it differs from what was sent last (or on the
 * nightly full re-send). Order pull: orders changed since the last pull are read and
 * handed to {@link OnlineOrderService}; the pull remembers how far it got, and never
 * moves past an order it could not save.
 * A job never runs twice at once.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnlineSyncService {

    /** How far back the first pull looks, to pick up orders still waiting to be packed. */
    static final Duration FIRST_PULL_LOOKBACK = Duration.ofDays(7);

    private final ShopifyGateway shopify;
    private final OnlineOrderService orders;
    private final SettingsService settings;
    private final NamedParameterJdbcTemplate jdbc;

    private final ReentrantLock stockLock = new ReentrantLock();
    private final ReentrantLock orderLock = new ReentrantLock();

    public record RunResult(boolean ok, int changed, String message) {}

    public boolean enabled() {
        return shopify.configured() && settings.getBoolean("online.sync-enabled", false);
    }

    // ------------------------------------------------------------------ stock

    public RunResult pushStock(boolean force) {
        if (!stockLock.tryLock()) return new RunResult(true, 0, "Already running.");
        Instant started = Instant.now();
        try {
            RunResult r = doPushStock(force);
            log(ShopifyKind.STOCK, started, r);
            return r;
        } catch (RuntimeException e) {
            RunResult r = new RunResult(false, 0, message(e));
            log(ShopifyKind.STOCK, started, r);
            return r;
        } finally {
            stockLock.unlock();
        }
    }

    private RunResult doPushStock(boolean force) {
        String location = setting("online.location-id");
        if (location.isBlank()) {
            throw ApiException.unprocessable("NO_LOCATION", "Choose the Shopify location to send stock to.");
        }
        long branch = settings.getInt("online.branch-id", 1);
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch);

        // Fill in Shopify's inventory item ids the first time a variant is pushed.
        List<String> missing = jdbc.queryForList("""
                select shopify_variant_id from catalog.variants
                where shopify_variant_id is not null and shopify_inventory_item_id is null""", p, String.class);
        if (!missing.isEmpty()) {
            Map<String, String> items = shopify.inventoryItemIds(missing);
            items.forEach((variant, item) -> jdbc.update(
                    "update catalog.variants set shopify_inventory_item_id = :i where shopify_variant_id = :v",
                    new MapSqlParameterSource("i", item).addValue("v", variant)));
        }

        List<Map<String, Object>> rows = jdbc.queryForList("""
                with reserved as (
                    select l.variant_id, sum(l.qty) as qty from online.order_lines l
                    join online.orders o on o.id = l.order_id
                    where o.status = 'OPEN' and o.branch_id = :b and l.variant_id is not null group by l.variant_id)
                select v.id, v.shopify_inventory_item_id as item,
                       greatest(coalesce(s.qty, 0) - coalesce(r.qty, 0), 0) as available, ps.qty as pushed
                from catalog.variants v
                left join inventory.stock_levels s on s.variant_id = v.id and s.branch_id = :b
                left join reserved r on r.variant_id = v.id
                left join online.pushed_stock ps on ps.variant_id = v.id
                where v.shopify_inventory_item_id is not null""", p);
        List<StockQty> send = new ArrayList<>();
        Map<Long, Integer> sent = new HashMap<>();
        for (Map<String, Object> r : rows) {
            int available = ((Number) r.get("available")).intValue();
            Number pushed = (Number) r.get("pushed");
            if (force || pushed == null || pushed.intValue() != available) {
                send.add(new StockQty((String) r.get("item"), available));
                sent.put(((Number) r.get("id")).longValue(), available);
            }
        }
        if (send.isEmpty()) return new RunResult(true, 0, "Shopify already has the right stock.");
        List<String> problems = shopify.setAvailable(location, send);
        if (!problems.isEmpty()) {
            return new RunResult(false, 0, "Shopify refused: " + String.join("; ", problems.stream().distinct().limit(3).toList()));
        }
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        sent.forEach((variant, qty) -> jdbc.update("""
                insert into online.pushed_stock (variant_id, qty, pushed_at) values (:v, :q, :t)
                on conflict (variant_id) do update set qty = excluded.qty, pushed_at = excluded.pushed_at""",
                new MapSqlParameterSource("v", variant).addValue("q", qty).addValue("t", now)));
        return new RunResult(true, send.size(), "Sent stock for " + send.size() + " item(s).");
    }

    // ------------------------------------------------------------------ orders

    public RunResult pullOrders() {
        if (!orderLock.tryLock()) return new RunResult(true, 0, "Already running.");
        Instant started = Instant.now();
        try {
            RunResult r = doPullOrders();
            log(ShopifyKind.ORDERS, started, r);
            return r;
        } catch (RuntimeException e) {
            RunResult r = new RunResult(false, 0, message(e));
            log(ShopifyKind.ORDERS, started, r);
            return r;
        } finally {
            orderLock.unlock();
        }
    }

    private RunResult doPullOrders() {
        Instant syncStarted = state("orders.sync-started").map(Instant::parse).orElseGet(() -> {
            Instant now = Instant.now();
            saveState("orders.sync-started", now.toString());
            return now;
        });
        Instant since = state("orders.since").map(Instant::parse).orElse(syncStarted.minus(FIRST_PULL_LOOKBACK));
        Instant newest = since;
        Instant oldestUnsaved = null;
        Map<OnlineOrderService.Outcome, Integer> count = new HashMap<>();
        List<String> problems = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 200; page++) {
            ShopifyGateway.OrdersPage pg = shopify.ordersUpdatedSince(since, cursor);
            for (Order o : pg.orders()) {
                if (!handle(o, syncStarted, count, problems) && o.updatedAt() != null
                        && (oldestUnsaved == null || o.updatedAt().isBefore(oldestUnsaved))) {
                    oldestUnsaved = o.updatedAt();
                }
                if (o.updatedAt() != null && o.updatedAt().isAfter(newest)) newest = o.updatedAt();
            }
            cursor = pg.nextCursor();
            if (cursor == null) break;
        }
        // An order that wasn't saved has no row to retry from, so the next pull starts just before it
        // (Shopify is asked for changes after this moment). Orders already saved are safe to read again.
        Instant next = oldestUnsaved == null ? newest : oldestUnsaved.minusSeconds(1);
        saveState("orders.since", next.toString());

        // Orders whose last step failed (no stock, closed month…) are tried again.
        for (Map<String, Object> s : orders.stuck()) {
            long id = ((Number) s.get("id")).longValue();
            try {
                if ("OPEN".equals(s.get("status"))) {
                    orders.fulfil(id, null);
                    count.merge(OnlineOrderService.Outcome.FULFILLED, 1, Integer::sum);
                } else {
                    orders.returnOrder(id);
                    count.merge(OnlineOrderService.Outcome.RETURNED, 1, Integer::sum);
                }
            } catch (RuntimeException e) {
                orders.flag(id, message(e));
            }
        }

        int changed = count.entrySet().stream().filter(e -> e.getKey() != OnlineOrderService.Outcome.SKIPPED
                && e.getKey() != OnlineOrderService.Outcome.UNCHANGED).mapToInt(Map.Entry::getValue).sum();
        String summary = summary(count);
        if (!problems.isEmpty()) {
            return new RunResult(false, changed, summary + " Problems: " + String.join("; ", problems.stream().limit(3).toList()));
        }
        return new RunResult(true, changed, summary);
    }

    /** False when the order itself could not be saved. A later step that failed is flagged on the saved order. */
    private boolean handle(Order o, Instant syncStarted, Map<OnlineOrderService.Outcome, Integer> count, List<String> problems) {
        OnlineOrderService.Step step;
        try {
            step = orders.record(o, syncStarted);
        } catch (RuntimeException e) {
            problems.add(o.name() + ": " + message(e));
            return false;
        }
        count.merge(step.outcome(), 1, Integer::sum);
        if (step.next() == null) return true;
        try {
            if (step.next() == OnlineOrderService.Action.FULFIL) {
                orders.fulfil(step.orderId(), o.fulfilledAt());
                count.merge(OnlineOrderService.Outcome.FULFILLED, 1, Integer::sum);
            } else {
                orders.returnOrder(step.orderId());
                count.merge(OnlineOrderService.Outcome.RETURNED, 1, Integer::sum);
            }
        } catch (RuntimeException e) {
            orders.flag(step.orderId(), message(e));
            problems.add(o.name() + ": " + message(e));
        }
        return true;
    }

    // ------------------------------------------------------------------ helpers

    private enum ShopifyKind { STOCK, ORDERS }

    private void log(ShopifyKind kind, Instant started, RunResult r) {
        if (!r.ok()) log.warn("Shopify {} sync: {}", kind, r.message());
        // Quiet runs that changed nothing are not worth a row each minute.
        if (r.ok() && r.changed() == 0 && hasRecentQuietRun(kind)) {
            touch(kind);
            return;
        }
        jdbc.update("""
                insert into online.sync_runs (kind, started_at, finished_at, ok, changed, message)
                values (:k, :s, now(), :ok, :c, :m)""",
                new MapSqlParameterSource("k", kind.name()).addValue("s", Timestamp.valueOf(LocalDateTime.ofInstant(started,
                        java.time.ZoneId.systemDefault()))).addValue("ok", r.ok()).addValue("c", r.changed())
                        .addValue("m", r.message() == null ? null : r.message().length() > 1000 ? r.message().substring(0, 1000) : r.message()));
        jdbc.update("delete from online.sync_runs where id in (select id from online.sync_runs order by id desc offset 500)",
                new MapSqlParameterSource());
    }

    private boolean hasRecentQuietRun(ShopifyKind kind) {
        List<Map<String, Object>> last = jdbc.queryForList(
                "select ok, changed from online.sync_runs where kind = :k order by id desc limit 1",
                new MapSqlParameterSource("k", kind.name()));
        return !last.isEmpty() && Boolean.TRUE.equals(last.get(0).get("ok")) && ((Number) last.get(0).get("changed")).intValue() == 0;
    }

    private void touch(ShopifyKind kind) {
        jdbc.update("""
                update online.sync_runs set started_at = now(), finished_at = now()
                where id = (select id from online.sync_runs where kind = :k order by id desc limit 1)""",
                new MapSqlParameterSource("k", kind.name()));
    }

    private static String summary(Map<OnlineOrderService.Outcome, Integer> c) {
        List<String> parts = new ArrayList<>();
        add(parts, c, OnlineOrderService.Outcome.NEW, "new");
        add(parts, c, OnlineOrderService.Outcome.FULFILLED, "delivered");
        add(parts, c, OnlineOrderService.Outcome.CANCELLED, "cancelled");
        add(parts, c, OnlineOrderService.Outcome.RETURNED, "returned");
        add(parts, c, OnlineOrderService.Outcome.UPDATED, "updated");
        return parts.isEmpty() ? "No order changes." : "Orders: " + String.join(", ", parts) + ".";
    }

    private static void add(List<String> parts, Map<OnlineOrderService.Outcome, Integer> c, OnlineOrderService.Outcome k, String label) {
        Integer n = c.get(k);
        if (n != null && n > 0) parts.add(n + " " + label);
    }

    private String setting(String key) {
        List<String> v = jdbc.queryForList("select value from core.settings where key = :k", new MapSqlParameterSource("k", key), String.class);
        return v.isEmpty() || v.get(0) == null ? "" : v.get(0).trim();
    }

    java.util.Optional<String> state(String key) {
        List<String> v = jdbc.queryForList("select value from online.sync_state where key = :k",
                new MapSqlParameterSource("k", key), String.class);
        return v.isEmpty() || v.get(0) == null ? java.util.Optional.empty() : java.util.Optional.of(v.get(0));
    }

    void saveState(String key, String value) {
        jdbc.update("""
                insert into online.sync_state (key, value, updated_at) values (:k, :v, now())
                on conflict (key) do update set value = excluded.value, updated_at = excluded.updated_at""",
                new MapSqlParameterSource("k", key).addValue("v", value));
    }

    private static String message(RuntimeException e) {
        String m = e instanceof ApiException a ? a.getMessage() : e.getClass().getSimpleName() + ": " + e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }
}
