package com.pos.closing.service;

import com.pos.closing.dto.ReadinessDto;
import com.pos.closing.dto.ReadinessDto.Check;
import com.pos.common.security.CurrentUserHolder;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What still has to be done before the shop starts selling on the system. */
@Service
@RequiredArgsConstructor
public class ReadinessService {

    private final NamedParameterJdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public ReadinessDto check() {
        long branch = CurrentUserHolder.require().branchId();
        MapSqlParameterSource b = new MapSqlParameterSource("b", branch);
        List<Check> out = new ArrayList<>();

        String phone = setting("shop.phone");
        String address = setting("shop.address");
        out.add(new Check("shop", "Shop name, phone and address on receipts",
                phone.isBlank() || address.isBlank() ? "TODO" : "DONE",
                phone.isBlank() || address.isBlank() ? "Add the phone and address customers see on the receipt."
                        : setting("shop.name") + " · " + phone, "/admin/settings"));

        long mustChange = count("select count(*) from auth.users where enabled and must_change_password", b);
        out.add(new Check("passwords", "Everyone has set their own password", mustChange == 0 ? "DONE" : "WARN",
                mustChange == 0 ? "No user is still on a first-start password."
                        : mustChange + " user(s) still have to change the password given to them.", "/admin/users"));

        long cashiers = count("""
                select count(distinct u.id) from auth.users u join auth.user_roles ur on ur.user_id = u.id
                join auth.roles r on r.id = ur.role_id where u.enabled and r.code in ('CASHIER', 'MANAGER')""", b);
        out.add(new Check("users", "Staff accounts for the counter", cashiers > 0 ? "DONE" : "TODO",
                cashiers > 0 ? cashiers + " cashier/manager account(s)." : "Make a user for each cashier; don't share the admin login.",
                "/admin/users"));

        long products = count("select count(*) from catalog.variants where active and price > 0", b);
        long noBarcode = count("select count(*) from catalog.variants where active and (barcode is null or barcode = '')", b);
        out.add(new Check("products", "Products with prices", products == 0 ? "TODO" : noBarcode > 0 ? "WARN" : "DONE",
                products == 0 ? "Add products or import them from Shopify."
                        : products + " items with a price" + (noBarcode > 0 ? "; " + noBarcode + " have no barcode yet." : "."),
                "/catalog/products"));

        BigDecimal stock = jdbc.queryForObject(
                "select coalesce(sum(round(qty * avg_cost, 2)), 0) from inventory.stock_levels where branch_id = :b", b, BigDecimal.class);
        out.add(new Check("stock", "Opening stock counted and entered", stock.signum() > 0 ? "DONE" : "TODO",
                stock.signum() > 0 ? "Stock at cost: Rs " + stock.toBigInteger() : "Count the shop and enter it as opening stock.",
                "/inventory/adjustments"));

        boolean opening = exists("select 1 from accounting.journal_entries where branch_id = :b and source_type = 'OPENING_BALANCES' and status = 'POSTED'", b);
        out.add(new Check("opening", "Opening cash, bank, supplier and customer balances", opening ? "DONE" : "TODO",
                opening ? "Opening balances are posted." : "Enter cash in the drawer, bank balance, what you owe suppliers and what customers owe you.",
                "/setup/opening"));

        BigDecimal equity = jdbc.queryForObject("""
                select coalesce(sum(l.credit) - sum(l.debit), 0) from accounting.journal_lines l
                join accounting.accounts a on a.id = l.account_id and a.system_key = 'OPENING_BALANCE'
                where l.branch_id = :b""", b, BigDecimal.class);
        if (opening || stock.signum() > 0) {
            out.add(new Check("capital", "Opening balance equity moved to owner's capital", equity.signum() == 0 ? "DONE" : "WARN",
                    equity.signum() == 0 ? "Nothing left in Opening balance equity."
                            : "Rs " + equity.toBigInteger() + " is still in Opening balance equity. Move it to capital once all opening figures are in.",
                    "/setup/opening"));
        }

        boolean balanced = Boolean.TRUE.equals(jdbc.queryForObject(
                "select coalesce(sum(debit), 0) = coalesce(sum(credit), 0) from accounting.journal_lines", b, Boolean.class));
        out.add(new Check("books", "Books balance", balanced ? "DONE" : "TODO",
                balanced ? "Total debits equal total credits." : "Debits and credits differ. Tell the system admin.",
                "/accounts/trial-balance"));

        boolean sold = exists("select 1 from sales.invoices where branch_id = :b", b);
        out.add(new Check("trial", "A test sale, return and shift close done", sold ? "DONE" : "WARN",
                sold ? "The till has been used." : "Practise one sale, one return and a shift close before the first customer.",
                "/pos"));

        int done = (int) out.stream().filter(c -> c.status().equals("DONE")).count();
        return new ReadinessDto(done, out.size(), out);
    }

    private String setting(String key) {
        List<String> v = jdbc.queryForList("select value from core.settings where key = :k",
                new MapSqlParameterSource("k", key), String.class);
        return v.isEmpty() || v.get(0) == null ? "" : v.get(0).trim();
    }

    private long count(String sql, MapSqlParameterSource p) {
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0 : n;
    }

    private boolean exists(String sql, MapSqlParameterSource p) {
        return !jdbc.queryForList(sql, p).isEmpty();
    }
}
