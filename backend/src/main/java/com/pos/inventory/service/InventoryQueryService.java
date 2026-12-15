package com.pos.inventory.service;

import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.common.web.PageResponse;
import com.pos.inventory.dto.response.MovementDto;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.dto.response.StockRowDto;
import com.pos.inventory.dto.response.SupplierBalanceDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only stock and document lists. */
@Service
@RequiredArgsConstructor
public class InventoryQueryService {

    private final NamedParameterJdbcTemplate jdbc;

    /** The working branch, or another one for users who see all branches. */
    public long branch(Long requested) {
        CurrentUser u = CurrentUserHolder.require();
        if (requested == null || requested == u.branchId()) return u.branchId();
        if (!u.hasPermission("branches.all")) {
            throw ApiException.forbidden("OTHER_BRANCH", "You can only see your own branch.");
        }
        return requested;
    }

    @Transactional(readOnly = true)
    public PageResponse<StockRowDto> stock(Long branchId, String q, boolean lowOnly, boolean inStockOnly, int page, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("b", branch(branchId)).addValue("q", q == null ? "" : q.trim())
                .addValue("low", lowOnly).addValue("instock", inStockOnly)
                .addValue("limit", Math.min(Math.max(size, 1), 500)).addValue("offset", Math.max(page, 0) * Math.min(Math.max(size, 1), 500));
        String where = """
                from catalog.variants v join catalog.products p on p.id = v.product_id
                left join inventory.stock_levels s on s.variant_id = v.id and s.branch_id = :b
                where v.active and p.active
                  and (:q = '' or lower(p.name) like lower('%' || :q || '%') or upper(p.article_code) like upper('%' || :q || '%')
                       or upper(v.sku) like upper('%' || :q || '%') or v.barcode = :q)
                  and (:low = false or (v.reorder_level > 0 and coalesce(s.qty, 0) <= v.reorder_level))
                  and (:instock = false or coalesce(s.qty, 0) <> 0)
                """;
        long total = jdbc.queryForObject("select count(*) " + where, p, Long.class);
        List<StockRowDto> rows = jdbc.query("""
                select v.id, p.id as pid, p.article_code, p.name, v.size, v.colour, v.sku, v.barcode, v.price,
                       coalesce(s.qty, 0) as qty, coalesce(s.avg_cost, 0) as avg_cost, v.reorder_level
                """ + where + " order by p.name, v.colour, " + com.pos.catalog.support.Sizes.sqlOrder("v.size")
                + " limit :limit offset :offset", p, (rs, i) -> {
            int qty = rs.getInt("qty");
            BigDecimal avg = rs.getBigDecimal("avg_cost");
            int reorder = rs.getInt("reorder_level");
            return new StockRowDto(rs.getLong("id"), rs.getLong("pid"), rs.getString("article_code"), rs.getString("name"),
                    rs.getString("size"), rs.getString("colour"), rs.getString("sku"), rs.getString("barcode"),
                    rs.getBigDecimal("price"), qty, avg.setScale(2, RoundingMode.HALF_UP),
                    avg.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP), reorder,
                    reorder > 0 && qty <= reorder);
        });
        return new PageResponse<>(rows, Math.max(page, 0), Math.min(Math.max(size, 1), 500), total);
    }

    /** Total stock value of a branch (must equal the Inventory account for that branch). */
    @Transactional(readOnly = true)
    public BigDecimal stockValue(Long branchId) {
        return jdbc.queryForObject("select coalesce(sum(round(qty * avg_cost, 2)), 0) from inventory.stock_levels where branch_id = :b",
                new MapSqlParameterSource("b", branch(branchId)), BigDecimal.class);
    }

    @Transactional(readOnly = true)
    public List<MovementDto> movements(long variantId, Long branchId) {
        return jdbc.query("""
                select occurred_at, movement_type, doc_type, doc_id, doc_no, qty_change, unit_cost, value, qty_after, created_by
                from inventory.stock_movements where variant_id = :v and branch_id = :b
                order by occurred_at desc, id desc limit 200""",
                new MapSqlParameterSource("v", variantId).addValue("b", branch(branchId)),
                (rs, i) -> new MovementDto(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2), rs.getString(3),
                        rs.getLong(4), rs.getString(5), rs.getInt(6), rs.getBigDecimal(7).setScale(2, RoundingMode.HALF_UP),
                        rs.getBigDecimal(8), rs.getInt(9), rs.getString(10)));
    }

    /** kind: PURCHASE, PURCHASE_RETURN, ADJUSTMENT, SUPPLIER_PAYMENT. */
    @Transactional(readOnly = true)
    public PageResponse<StockDocDto> documents(String kind, LocalDate from, LocalDate to, Long supplierId, Long branchId,
            int page, int size) {
        String sql = switch (kind) {
            case "PURCHASE" -> """
                    select d.id, d.purchase_no as no, 'PURCHASE' as kind, d.purchase_date as dt, d.branch_id, d.supplier_id,
                           s.name as supplier, d.supplier_invoice_no as ref, d.notes, d.total, d.due_date, d.journal_entry_id,
                           d.created_at, d.created_by
                    from inventory.purchases d join party.suppliers s on s.id = d.supplier_id
                    where d.purchase_date between :from and :to and d.branch_id = :b and (:sup = 0 or d.supplier_id = :sup)""";
            case "PURCHASE_RETURN" -> """
                    select d.id, d.return_no, 'PURCHASE_RETURN', d.return_date, d.branch_id, d.supplier_id, s.name, null, d.reason,
                           d.total, null, d.journal_entry_id, d.created_at, d.created_by
                    from inventory.purchase_returns d join party.suppliers s on s.id = d.supplier_id
                    where d.return_date between :from and :to and d.branch_id = :b and (:sup = 0 or d.supplier_id = :sup)""";
            case "ADJUSTMENT" -> """
                    select d.id, d.adjustment_no, d.kind, d.adjustment_date, d.branch_id, null, null, null, d.reason,
                           d.total_value, null, d.journal_entry_id, d.created_at, d.created_by
                    from inventory.adjustments d
                    where d.adjustment_date between :from and :to and d.branch_id = :b and :sup = 0""";
            case "SUPPLIER_PAYMENT" -> """
                    select d.id, d.payment_no, 'SUPPLIER_PAYMENT', d.payment_date, d.branch_id, d.supplier_id, s.name,
                           d.reference, a.name, d.amount, null, d.journal_entry_id, d.created_at, d.created_by
                    from inventory.supplier_payments d join party.suppliers s on s.id = d.supplier_id
                    join accounting.accounts a on a.id = d.paid_from_account
                    where d.payment_date between :from and :to and d.branch_id = :b and (:sup = 0 or d.supplier_id = :sup)""";
            default -> throw ApiException.badRequest("KIND_UNKNOWN", "Unknown document kind.");
        };
        int lim = Math.min(Math.max(size, 1), 200);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to))
                .addValue("b", branch(branchId)).addValue("sup", supplierId == null ? 0 : supplierId)
                .addValue("limit", lim).addValue("offset", Math.max(page, 0) * lim);
        long total = jdbc.queryForObject("select count(*) from (" + sql + ") x", p, Long.class);
        List<StockDocDto> rows = jdbc.query("select * from (" + sql + ") x order by 4 desc, 1 desc limit :limit offset :offset", p,
                (rs, i) -> new StockDocDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(),
                        rs.getLong(5), (Long) rs.getObject(6, Long.class), rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getBigDecimal(10), rs.getDate(11) == null ? null : rs.getDate(11).toLocalDate(),
                        (Long) rs.getObject(12, Long.class), rs.getTimestamp(13).toLocalDateTime(), rs.getString(14), List.of()));
        return new PageResponse<>(rows, Math.max(page, 0), lim, total);
    }

    /** What we owe each supplier, from the Accounts payable lines tagged with the supplier. */
    @Transactional(readOnly = true)
    public List<SupplierBalanceDto> supplierBalances(boolean nonZeroOnly) {
        return jdbc.query("""
                select s.id, s.name, s.phone,
                       coalesce((select sum(l.credit) - sum(l.debit) from accounting.journal_lines l
                                 join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_PAYABLE'
                                 where l.party_type = 'SUPPLIER' and l.party_id = s.id), 0) as balance
                from party.suppliers s order by s.name""", new MapSqlParameterSource(), (rs, i) ->
                new SupplierBalanceDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)))
                .stream().filter(b -> !nonZeroOnly || b.balance().signum() != 0)
                .toList();
    }

    public record StatementRow(LocalDate date, String entryNo, String sourceType, String narration, BigDecimal debit,
            BigDecimal credit, BigDecimal balance) {}

    public record Statement(long supplierId, String name, LocalDate from, LocalDate to, BigDecimal opening,
            BigDecimal closing, List<StatementRow> rows) {}

    /** Supplier ledger: credit = we owe more (purchases), debit = we owe less (payments, returns). */
    @Transactional(readOnly = true)
    public Statement supplierStatement(long supplierId, LocalDate from, LocalDate to) {
        String name = jdbc.query("select name from party.suppliers where id = :id", new MapSqlParameterSource("id", supplierId),
                (rs, i) -> rs.getString(1)).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
        MapSqlParameterSource p = new MapSqlParameterSource("s", supplierId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
        String base = """
                from accounting.journal_lines l join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_PAYABLE'
                join accounting.journal_entries e on e.id = l.entry_id
                where l.party_type = 'SUPPLIER' and l.party_id = :s""";
        BigDecimal opening = jdbc.queryForObject("select coalesce(sum(l.credit) - sum(l.debit), 0) " + base
                + " and l.entry_date < :from", p, BigDecimal.class);
        BigDecimal[] run = {opening};
        List<StatementRow> rows = jdbc.query("select l.entry_date, e.entry_no, e.source_type, e.narration, l.debit, l.credit "
                + base + " and l.entry_date between :from and :to order by l.entry_date, l.entry_id", p, (rs, i) -> {
            run[0] = run[0].add(rs.getBigDecimal(6)).subtract(rs.getBigDecimal(5));
            return new StatementRow(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getString(4),
                    rs.getBigDecimal(5), rs.getBigDecimal(6), run[0]);
        });
        return new Statement(supplierId, name, from, to, opening, run[0], rows);
    }
}
