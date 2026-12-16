package com.pos.inventory.service;

import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of stock quantities. Rules:
 * <ul>
 *   <li>Rows are locked (SELECT … FOR UPDATE) in item-id order, so two tills
 *       selling the same last piece can't both succeed and can't deadlock.</li>
 *   <li>Stock can't go below zero unless the "allow negative stock" setting is on.</li>
 *   <li>Weighted average cost: stock in at its cost changes the average; stock out
 *       leaves at the current average. Every change is written to stock_movements.</li>
 * </ul>
 * The value of each movement is what the inventory account must move by.
 */
@Service
@RequiredArgsConstructor
public class StockService {

    private final JdbcTemplate jdbc;
    private final SettingsService settings;

    /** unitCost: for stock in; null means "at the current average cost". */
    public record Change(long variantId, int qty, BigDecimal unitCost) {}

    /** value is signed: positive for stock in, negative for stock out (2 decimals). */
    public record Applied(long variantId, int qtyChange, BigDecimal unitCost, BigDecimal value, int qtyAfter) {}

    public record Level(int qty, BigDecimal avgCost) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Applied> apply(long branchId, List<Change> changes, String movementType, String docType, long docId,
            String docNo) {
        return apply(branchId, changes, movementType, docType, docId, docNo, false);
    }

    /**
     * evenIfShort: let stock go below zero whatever the setting says, for something
     * that already happened (a sale the till made while it was offline).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Applied> apply(long branchId, List<Change> changes, String movementType, String docType, long docId,
            String docNo, boolean evenIfShort) {
        boolean allowNegative = evenIfShort || settings.getBoolean("inventory.allow-negative-stock", false);
        List<Change> ordered = new ArrayList<>(changes);
        ordered.sort(Comparator.comparingLong(Change::variantId));
        List<Applied> out = new ArrayList<>();
        List<String> shortages = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Change c : ordered) {
            if (c.qty() == 0) continue;
            Level level = lock(branchId, c.variantId());
            int newQty = level.qty() + c.qty();
            BigDecimal unitCost;
            BigDecimal newAvg = level.avgCost();
            if (c.qty() > 0) {
                unitCost = c.unitCost() != null ? c.unitCost() : level.avgCost();
                if (level.qty() <= 0) {
                    newAvg = unitCost;
                } else {
                    newAvg = level.avgCost().multiply(BigDecimal.valueOf(level.qty()))
                            .add(unitCost.multiply(BigDecimal.valueOf(c.qty())))
                            .divide(BigDecimal.valueOf(newQty), 4, RoundingMode.HALF_UP);
                }
            } else {
                unitCost = level.avgCost().signum() > 0 || c.unitCost() == null ? level.avgCost() : c.unitCost();
                if (newQty < 0 && !allowNegative) {
                    shortages.add(sku(c.variantId()) + " (in stock " + Math.max(level.qty(), 0) + ", needed "
                            + (-c.qty()) + ")");
                    continue;
                }
            }
            BigDecimal value = unitCost.multiply(BigDecimal.valueOf(c.qty())).setScale(2, RoundingMode.HALF_UP);
            jdbc.update("update inventory.stock_levels set qty = ?, avg_cost = ?, updated_at = ? "
                    + "where branch_id = ? and variant_id = ?", newQty, newAvg.setScale(4, RoundingMode.HALF_UP),
                    Timestamp.valueOf(now), branchId, c.variantId());
            jdbc.update("""
                    insert into inventory.stock_movements (branch_id, variant_id, qty_change, unit_cost, value, qty_after,
                        movement_type, doc_type, doc_id, doc_no, occurred_at, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    branchId, c.variantId(), c.qty(), unitCost.setScale(4, RoundingMode.HALF_UP), value, newQty,
                    movementType, docType, docId, docNo, Timestamp.valueOf(now), CurrentUserHolder.actor());
            out.add(new Applied(c.variantId(), c.qty(), unitCost, value, newQty));
        }
        if (!shortages.isEmpty()) {
            throw ApiException.conflict("INSUFFICIENT_STOCK", "Not enough stock: " + String.join("; ", shortages) + ".");
        }
        return out;
    }

    /** Current level without locking (screens and reports). */
    public Level peek(long branchId, long variantId) {
        List<Level> l = jdbc.query("select qty, avg_cost from inventory.stock_levels where branch_id = ? and variant_id = ?",
                (rs, i) -> new Level(rs.getInt(1), rs.getBigDecimal(2)), branchId, variantId);
        return l.isEmpty() ? new Level(0, BigDecimal.ZERO) : l.getFirst();
    }

    /** Locks the row, creating it at zero if this branch never held the item. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Level lock(long branchId, long variantId) {
        jdbc.update("insert into inventory.stock_levels (branch_id, variant_id, qty, avg_cost, updated_at) "
                + "values (?, ?, 0, 0, now()) on conflict do nothing", branchId, variantId);
        return jdbc.queryForObject("select qty, avg_cost from inventory.stock_levels "
                        + "where branch_id = ? and variant_id = ? for update",
                (rs, i) -> new Level(rs.getInt(1), rs.getBigDecimal(2)), branchId, variantId);
    }

    private String sku(long variantId) {
        List<String> s = jdbc.queryForList("select sku from catalog.variants where id = ?", String.class, variantId);
        return s.isEmpty() ? "item " + variantId : s.getFirst();
    }
}
