package com.pos.sales.service;

import com.pos.accounting.repository.PaymentMethodRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.common.web.PageResponse;
import com.pos.core.repository.BranchRepository;
import com.pos.core.service.SettingsService;
import com.pos.party.repository.SalesmanRepository;
import com.pos.sales.dto.response.InvoiceDto;
import com.pos.sales.dto.response.InvoiceSummaryDto;
import com.pos.sales.dto.response.ShiftDto;
import com.pos.sales.dto.response.TillDto;
import com.pos.sales.repository.ShiftRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the till: what the till screen loads, bills for receipts and the bills list. */
@Service
@RequiredArgsConstructor
public class SalesQueryService {

    private final NamedParameterJdbcTemplate jdbc;
    private final ShiftRepository shifts;
    private final PaymentMethodRepository methods;
    private final SalesmanRepository salesmen;
    private final BranchRepository branches;
    private final SettingsService settings;

    @Transactional(readOnly = true)
    public TillDto till() {
        CurrentUser u = CurrentUserHolder.require();
        ShiftDto shift = shifts.findOpen(u.id(), u.branchId()).map(ShiftDto::of).orElse(null);
        List<TillDto.Method> pm = methods.findAllByOrderBySortOrderAsc().stream()
                .filter(m -> m.isActive())
                .map(m -> new TillDto.Method(m.getCode(), m.getName(), m.getKind())).toList();
        List<TillDto.SalesmanRef> sm = salesmen.findAllByOrderByNameAsc().stream()
                .filter(s -> s.isActive() && (s.getBranchId() == null || s.getBranchId() == u.branchId()))
                .map(s -> new TillDto.SalesmanRef(s.getId(), s.getName())).toList();
        return new TillDto(shift, branchName(u.branchId()), pm, sm,
                BigDecimal.valueOf(settings.getInt("sales.cashier-max-discount-percent", 10)),
                settings.getInt("sales.round-to", 1), u.hasPermission(CheckoutService.DISCOUNT_PERMISSION), shop(),
                cashAccounts(), new TillDto.Loyalty(settings.getBoolean("loyalty.enabled", false),
                        settings.getInt("loyalty.points-per-100", 1), settings.getInt("loyalty.point-value", 1),
                        settings.getInt("loyalty.min-redeem", 100)));
    }

    @Transactional(readOnly = true)
    public InvoiceDto invoice(long id) {
        MapSqlParameterSource p = new MapSqlParameterSource("id", id);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select i.*, c.name as customer_name, c.phone as customer_phone, s.name as salesman_name
                from sales.invoices i
                left join party.customers c on c.id = i.customer_id
                left join party.salesmen s on s.id = i.salesman_id
                where i.id = :id""", p);
        if (rows.isEmpty()) throw ApiException.notFound("INVOICE_NOT_FOUND", "Bill not found.");
        Map<String, Object> r = rows.getFirst();
        checkBranch(((Number) r.get("branch_id")).longValue());
        List<InvoiceDto.Line> lines = jdbc.query("""
                select l.line_no, l.variant_id, v.sku, v.barcode, p.name, v.colour, v.size, l.qty, l.unit_price,
                       l.discount, l.line_total, l.id,
                       (select coalesce(sum(rl.qty), 0) from sales.return_lines rl where rl.invoice_line_id = l.id) as returned
                from sales.invoice_lines l
                join catalog.variants v on v.id = l.variant_id
                join catalog.products p on p.id = v.product_id
                where l.invoice_id = :id order by l.line_no""", p, (rs, i) -> {
            String options = String.join(" / ", java.util.stream.Stream.of(rs.getString(6), rs.getString(7))
                    .filter(x -> x != null && !x.isBlank()).toList());
            return new InvoiceDto.Line(rs.getLong(12), rs.getInt(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                    options.isEmpty() ? rs.getString(5) : rs.getString(5) + " — " + options, rs.getInt(8),
                    rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getInt(13));
        });
        List<InvoiceDto.Payment> pays = jdbc.query("""
                select ip.method_code, m.name, ip.kind, ip.amount, ip.reference
                from sales.invoice_payments ip join accounting.payment_methods m on m.id = ip.payment_method_id
                where ip.invoice_id = :id order by ip.line_no""", p,
                (rs, i) -> new InvoiceDto.Payment(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                        rs.getString(5)));
        List<InvoiceDto.ReturnRef> returns = jdbc.query("""
                select id, return_no, returned_at, total, refund_method from sales.returns
                where invoice_id = :id order by id""", p,
                (rs, i) -> new InvoiceDto.ReturnRef(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toLocalDateTime(),
                        rs.getBigDecimal(4), rs.getString(5)));
        long shiftId = ((Number) r.get("shift_id")).longValue();
        boolean shiftOpen = Boolean.TRUE.equals(jdbc.queryForObject(
                "select status = 'OPEN' from sales.shifts where id = :s", new MapSqlParameterSource("s", shiftId), Boolean.class));
        long branchId = ((Number) r.get("branch_id")).longValue();
        return new InvoiceDto(id, (String) r.get("invoice_no"), branchId, branchName(branchId),
                ((Number) r.get("shift_id")).longValue(), ((java.sql.Date) r.get("invoice_date")).toLocalDate(),
                ((java.sql.Timestamp) r.get("sold_at")).toLocalDateTime(), (String) r.get("cashier"),
                longOrNull(r.get("customer_id")), (String) r.get("customer_name"), (String) r.get("customer_phone"),
                longOrNull(r.get("salesman_id")), (String) r.get("salesman_name"), (String) r.get("status"),
                (BigDecimal) r.get("gross"), (BigDecimal) r.get("discount"), (BigDecimal) r.get("round_off"),
                (BigDecimal) r.get("total"), (BigDecimal) r.get("tendered"), (BigDecimal) r.get("change_due"),
                (String) r.get("discount_approved_by"), (String) r.get("notes"), longOrNull(r.get("journal_entry_id")),
                lines, pays, shop(),
                r.get("voided_at") == null ? null : ((java.sql.Timestamp) r.get("voided_at")).toLocalDateTime(),
                (String) r.get("voided_by"), (String) r.get("void_reason"), returns, shiftOpen, loyalty(id, longOrNull(r.get("customer_id"))));
    }

    private InvoiceDto.Loyalty loyalty(long invoiceId, Long customerId) {
        if (customerId == null) return null;
        Map<String, Object> m = jdbc.queryForMap("""
                select coalesce(sum(points) filter (where kind = 'EARN'), 0) as earned,
                       coalesce(-sum(points) filter (where kind = 'REDEEM'), 0) as redeemed
                from party.loyalty_entries where invoice_id = :i""", new MapSqlParameterSource("i", invoiceId));
        Integer balance = jdbc.queryForObject("select coalesce(sum(points), 0) from party.loyalty_entries where customer_id = :c",
                new MapSqlParameterSource("c", customerId), Integer.class);
        return new InvoiceDto.Loyalty(((Number) m.get("earned")).intValue(), ((Number) m.get("redeemed")).intValue(),
                balance == null ? 0 : balance);
    }

    /** Bills of the caller's branch, newest first. q matches the bill number or the customer's name/phone. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceSummaryDto> search(LocalDate from, LocalDate to, String q, Long shiftId, int page, int size) {
        CurrentUser u = CurrentUserHolder.require();
        int lim = Math.min(Math.max(size, 1), 200);
        MapSqlParameterSource p = new MapSqlParameterSource("b", u.branchId())
                .addValue("from", from).addValue("to", to).addValue("q", q == null ? "" : q.trim())
                .addValue("shift", shiftId == null ? 0L : shiftId)
                .addValue("limit", lim).addValue("offset", Math.max(page, 0) * lim);
        String where = """
                from sales.invoices i left join party.customers c on c.id = i.customer_id
                where i.branch_id = :b and i.invoice_date between :from and :to
                  and (:shift = 0 or i.shift_id = :shift)
                  and (:q = '' or upper(i.invoice_no) like upper('%' || :q || '%')
                       or lower(c.name) like lower('%' || :q || '%') or c.phone like '%' || :q || '%')
                """;
        long total = Objects.requireNonNull(jdbc.queryForObject("select count(*) " + where, p, Long.class));
        List<InvoiceSummaryDto> rows = jdbc.query("""
                select i.id, i.invoice_no, i.sold_at, i.cashier, c.name, i.total, i.status,
                       (select coalesce(sum(l.qty), 0) from sales.invoice_lines l where l.invoice_id = i.id) as pieces,
                       (select string_agg(m.name, ', ' order by ip.line_no) from sales.invoice_payments ip
                          join accounting.payment_methods m on m.id = ip.payment_method_id where ip.invoice_id = i.id) as paid_by
                """ + where + " order by i.sold_at desc, i.id desc limit :limit offset :offset", p,
                (rs, i) -> new InvoiceSummaryDto(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toLocalDateTime(),
                        rs.getString(4), rs.getString(5), rs.getInt(8), rs.getBigDecimal(6), rs.getString(7),
                        rs.getString(9)));
        return new PageResponse<>(rows, Math.max(page, 0), lim, total);
    }

    private List<TillDto.AccountRef> cashAccounts() {
        return jdbc.query("""
                select id, code, name, type from accounting.accounts
                where is_postable and active and coalesce(system_key, '') <> 'CASH'
                  and (type = 'EXPENSE' or system_key in ('BANK', 'JAZZCASH', 'EASYPAISA', 'OWNER_DRAWINGS', 'OWNER_CAPITAL'))
                order by code""", new MapSqlParameterSource(),
                (rs, i) -> new TillDto.AccountRef(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    /** What a customer owes on account: Accounts receivable lines tagged with the customer. */
    @Transactional(readOnly = true)
    public BigDecimal customerBalance(long customerId) {
        BigDecimal b = jdbc.queryForObject("""
                select coalesce(sum(l.debit) - sum(l.credit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'ACCOUNTS_RECEIVABLE'
                where l.party_type = 'CUSTOMER' and l.party_id = :c""", new MapSqlParameterSource("c", customerId),
                BigDecimal.class);
        return b == null ? BigDecimal.ZERO : b;
    }

    InvoiceDto.Shop shop() {
        Map<String, String> s = settings.all();
        return new InvoiceDto.Shop(s.getOrDefault("shop.name", "Shop"), s.getOrDefault("shop.phone", ""),
                s.getOrDefault("shop.address", ""), s.getOrDefault("receipt.footer", ""),
                s.getOrDefault("shop.tagline", ""), s.getOrDefault("shop.tax-no", ""), s.getOrDefault("shop.website", ""),
                s.getOrDefault("shop.social", ""), s.getOrDefault("receipt.policy", ""));
    }

    private String branchName(long branchId) {
        return branches.findById(branchId).map(b -> b.getName()).orElse("");
    }

    /** Bills of other branches only for users who work across branches. */
    private void checkBranch(long branchId) {
        CurrentUser u = CurrentUserHolder.require();
        if (branchId != u.branchId() && !u.hasPermission("branches.all")) {
            throw ApiException.notFound("INVOICE_NOT_FOUND", "Bill not found.");
        }
    }

    private static Long longOrNull(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    /** Active items, as the till's barcode lookup returns them. */
    @Transactional(readOnly = true)
    public List<com.pos.catalog.dto.response.VariantLookupDto> tillCatalog() {
        return jdbc.query("""
                select v.id, p.id, p.article_code, p.name, v.size, v.colour, v.sku, v.barcode, v.price, v.active
                from catalog.variants v join catalog.products p on p.id = v.product_id
                where v.active and p.active order by v.id""", new MapSqlParameterSource(),
                (rs, i) -> new com.pos.catalog.dto.response.VariantLookupDto(rs.getLong(1), rs.getLong(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getBigDecimal(9), rs.getBoolean(10)));
    }

    /**
     * An item for the till's quick picks, with what is on the shelf, how many sold lately,
     * how many sizes/colours its product comes in, and the product's category.
     */
    public record QuickItem(com.pos.catalog.dto.response.VariantLookupDto item, int stock, int sold, int variants, String category) {}

    /** A category the till can filter its quick picks by, with how many of its items are in stock here. */
    public record TillCategory(long id, String name, int inStock) {}

    private static final String QUICK_COLS = """
            select v.id, p.id, p.article_code, p.name, v.size, v.colour, v.sku, v.barcode, v.price, v.active,
                   coalesce(sl.qty, 0) as stock, coalesce(t.sold, 0) as sold,
                   (select count(*) from catalog.variants vv where vv.product_id = p.id and vv.active) as variants,
                   c.name as category
            """;

    private static final org.springframework.jdbc.core.RowMapper<QuickItem> QUICK_MAP = (rs, i) -> new QuickItem(
            new com.pos.catalog.dto.response.VariantLookupDto(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBigDecimal(9), rs.getBoolean(10)),
            rs.getInt(11), rs.getInt(12), rs.getInt(13), rs.getString(14));

    /**
     * Without a category: the 12 best sellers of the user's branch over the last 30 days, or,
     * while nothing has sold yet, the newest items in stock. With a category: one tile per
     * product of that category (its variant with the most stock), best sellers first.
     */
    @Transactional(readOnly = true)
    public List<QuickItem> quickItems(Long categoryId) {
        long branch = CurrentUserHolder.require().branchId();
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch).addValue("c", categoryId);
        String sold = """
                with t as (
                    select l.variant_id, sum(l.qty) as sold from sales.invoice_lines l
                    join sales.invoices i on i.id = l.invoice_id
                    where i.branch_id = :b and i.status = 'POSTED' and i.invoice_date >= current_date - 30
                    group by l.variant_id)
                """;
        if (categoryId != null) {
            return jdbc.query(sold + """
                    select * from (
                    """ + QUICK_COLS + """
                    , row_number() over (partition by p.id order by coalesce(sl.qty, 0) desc, v.id) as rn,
                      sum(coalesce(t.sold, 0)) over (partition by p.id) as product_sold
                    from catalog.variants v join catalog.products p on p.id = v.product_id
                    left join catalog.categories c on c.id = p.category_id
                    left join inventory.stock_levels sl on sl.variant_id = v.id and sl.branch_id = :b
                    left join t on t.variant_id = v.id
                    where v.active and p.active and p.category_id = :c) x
                    where rn = 1 order by product_sold desc, stock desc, 1 desc limit 24""", p, QUICK_MAP);
        }
        List<QuickItem> top = jdbc.query(sold + QUICK_COLS + """
                from t join catalog.variants v on v.id = t.variant_id join catalog.products p on p.id = v.product_id
                left join catalog.categories c on c.id = p.category_id
                left join inventory.stock_levels sl on sl.variant_id = v.id and sl.branch_id = :b
                where v.active and p.active order by t.sold desc, v.id limit 12""", p, QUICK_MAP);
        if (top.size() >= 12) return top;
        // Fewer than 12 best sellers: fill the shelf with the newest items in stock.
        List<Long> have = top.stream().map((q) -> q.item().variantId()).toList();
        p.addValue("have", have.isEmpty() ? List.of(-1L) : have).addValue("room", 24 - top.size());
        List<QuickItem> more = jdbc.query(sold + QUICK_COLS + """
                from catalog.variants v join catalog.products p on p.id = v.product_id
                left join catalog.categories c on c.id = p.category_id
                join inventory.stock_levels sl on sl.variant_id = v.id and sl.branch_id = :b and sl.qty > 0
                left join t on t.variant_id = v.id
                where v.active and p.active and v.id not in (:have) order by v.id desc limit :room""", p, QUICK_MAP);
        List<QuickItem> all = new java.util.ArrayList<>(top);
        all.addAll(more);
        return all;
    }

    /** Every size and colour of one product with this branch's stock, for the till's picker. */
    @Transactional(readOnly = true)
    public List<QuickItem> productVariants(long productId) {
        long branch = CurrentUserHolder.require().branchId();
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch).addValue("p", productId);
        return jdbc.query("with t as (select null::bigint as variant_id, 0 as sold) " + QUICK_COLS + """
                from catalog.variants v join catalog.products p on p.id = v.product_id
                left join catalog.categories c on c.id = p.category_id
                left join inventory.stock_levels sl on sl.variant_id = v.id and sl.branch_id = :b
                left join t on false
                where v.active and p.id = :p order by v.colour nulls first, v.id""", p, QUICK_MAP);
    }

    /** Active categories that have something in stock at the user's branch. */
    @Transactional(readOnly = true)
    public List<TillCategory> tillCategories() {
        long branch = CurrentUserHolder.require().branchId();
        return jdbc.query("""
                select c.id, c.name, count(distinct p.id) from catalog.categories c
                join catalog.products p on p.category_id = c.id and p.active
                join catalog.variants v on v.product_id = p.id and v.active
                join inventory.stock_levels sl on sl.variant_id = v.id and sl.branch_id = :b and sl.qty > 0
                where c.active group by c.id, c.name order by c.name""",
                new MapSqlParameterSource("b", branch), (rs, i) -> new TillCategory(rs.getLong(1), rs.getString(2), rs.getInt(3)));
    }
}
