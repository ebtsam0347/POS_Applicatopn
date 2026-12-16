package com.pos.closing.service;

import com.pos.accounting.dto.response.JournalEntryDto;
import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.closing.dto.OpeningBalancesRequest;
import com.pos.closing.dto.OpeningStatusDto;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.party.repository.CustomerRepository;
import com.pos.party.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opening balances, posted as one balanced journal entry for the user's branch:
 * cash, bank and other accounts as given, suppliers on Accounts payable, customers
 * on Accounts receivable, and the difference on Opening balance equity. Once
 * everything is in, "move to capital" empties Opening balance equity into Owner's capital.
 */
@Service
@RequiredArgsConstructor
public class OpeningBalanceService {

    static final String SOURCE = "OPENING_BALANCES";
    static final String TO_CAPITAL = "OPENING_TO_CAPITAL";

    /** Accounts that get their opening balance some other way. */
    private static final Set<String> NOT_HERE = Set.of("INVENTORY", "INVENTORY_TRANSIT", "ACCOUNTS_RECEIVABLE",
            "ACCOUNTS_PAYABLE", "OPENING_BALANCE", "RETAINED_EARNINGS");

    private final JournalService journal;
    private final AccountService accounts;
    private final SupplierRepository suppliers;
    private final CustomerRepository customers;
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditService audit;

    @Transactional
    public JournalEntryDto post(OpeningBalancesRequest req) {
        if (req.date().isAfter(LocalDate.now())) {
            throw ApiException.badRequest("FUTURE_DATE", "Opening balances can't be dated in the future.");
        }
        long branch = CurrentUserHolder.require().branchId();
        List<PostLine> lines = new ArrayList<>();
        Set<Long> seen = new HashSet<>();

        for (OpeningBalancesRequest.AccountLine l : nz(req.accounts())) {
            BigDecimal dr = l.debit() == null ? BigDecimal.ZERO : l.debit();
            BigDecimal cr = l.credit() == null ? BigDecimal.ZERO : l.credit();
            if (dr.signum() > 0 && cr.signum() > 0) {
                throw ApiException.badRequest("BOTH_SIDES", "Give each account a debit or a credit, not both.");
            }
            if (dr.signum() == 0 && cr.signum() == 0) continue;
            Account a = accounts.require(l.accountId());
            if (!seen.add(a.getId())) {
                throw ApiException.badRequest("DUPLICATE_ACCOUNT", a.getName() + " is listed twice.");
            }
            if (a.getType() == Account.Type.INCOME || a.getType() == Account.Type.EXPENSE) {
                throw ApiException.badRequest("NOT_BALANCE_SHEET",
                        a.getName() + " is an income or expense account; it starts at zero.");
            }
            if (a.getSystemKey() != null && NOT_HERE.contains(a.getSystemKey())) {
                throw ApiException.badRequest("USE_OTHER_SCREEN", switch (a.getSystemKey()) {
                    case "INVENTORY", "INVENTORY_TRANSIT" -> "Enter stock as opening stock under Stock adjustments.";
                    case "ACCOUNTS_RECEIVABLE" -> "List what each customer owes under Customers instead.";
                    case "ACCOUNTS_PAYABLE" -> "List what you owe each supplier under Suppliers instead.";
                    default -> a.getName() + " is filled in by the system.";
                });
            }
            lines.add(new PostLine(a.getId(), dr, cr, null, null, "Opening balance"));
        }

        long payables = accounts.bySystemKey("ACCOUNTS_PAYABLE").getId();
        Set<Long> partySeen = new HashSet<>();
        for (OpeningBalancesRequest.PartyLine p : nz(req.suppliers())) {
            var s = suppliers.findById(p.partyId())
                    .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
            if (!partySeen.add(p.partyId())) throw ApiException.badRequest("DUPLICATE_SUPPLIER", s.getName() + " is listed twice.");
            lines.add(new PostLine(payables, BigDecimal.ZERO, p.amount(), "SUPPLIER", s.getId(), "Opening: owed to " + s.getName()));
        }
        long receivable = accounts.bySystemKey("ACCOUNTS_RECEIVABLE").getId();
        partySeen.clear();
        for (OpeningBalancesRequest.PartyLine p : nz(req.customers())) {
            var c = customers.findById(p.partyId())
                    .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "Customer not found."));
            if (!partySeen.add(p.partyId())) throw ApiException.badRequest("DUPLICATE_CUSTOMER", c.getName() + " is listed twice.");
            lines.add(new PostLine(receivable, p.amount(), BigDecimal.ZERO, "CUSTOMER", c.getId(), "Opening: owed by " + c.getName()));
        }
        if (lines.isEmpty()) throw ApiException.badRequest("NOTHING_TO_POST", "Enter at least one balance.");

        BigDecimal diff = lines.stream().map(l -> l.debit().subtract(l.credit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        long equity = accounts.bySystemKey("OPENING_BALANCE").getId();
        if (diff.signum() > 0) lines.add(PostLine.credit(equity, diff));
        if (diff.signum() < 0) lines.add(PostLine.debit(equity, diff.negate()));

        String narration = "Opening balances" + (req.note() == null || req.note().isBlank() ? "" : ": " + req.note().trim());
        JournalEntry e = journal.post(new JournalService.PostRequest(req.date(), branch, SOURCE, null, null, narration, lines, null));
        audit.record("opening.posted", "journal_entry", e.getId(), null,
                Map.of("accounts", nz(req.accounts()).size(), "suppliers", nz(req.suppliers()).size(),
                        "customers", nz(req.customers()).size()));
        return journal.get(e.getId());
    }

    /** Empties Opening balance equity into Owner's capital, once every opening balance is in. */
    @Transactional
    public JournalEntryDto moveToCapital(LocalDate date) {
        long branch = CurrentUserHolder.require().branchId();
        Account equity = accounts.bySystemKey("OPENING_BALANCE");
        BigDecimal balance = creditBalance(equity.getId(), branch);
        if (balance.signum() == 0) {
            throw ApiException.unprocessable("NOTHING_TO_MOVE", "Opening balance equity is already zero.");
        }
        long capital = accounts.bySystemKey("OWNER_CAPITAL").getId();
        List<PostLine> lines = balance.signum() > 0
                ? List.of(PostLine.debit(equity.getId(), balance), PostLine.credit(capital, balance))
                : List.of(PostLine.debit(capital, balance.negate()), PostLine.credit(equity.getId(), balance.negate()));
        JournalEntry e = journal.post(new JournalService.PostRequest(date, branch, TO_CAPITAL, null, null,
                "Opening balance equity moved to owner's capital", lines, null));
        audit.record("opening.moved-to-capital", "journal_entry", e.getId(), null, Map.of("amount", balance));
        return journal.get(e.getId());
    }

    @Transactional(readOnly = true)
    public OpeningStatusDto status() {
        long branch = CurrentUserHolder.require().branchId();
        MapSqlParameterSource p = new MapSqlParameterSource("b", branch);
        List<OpeningStatusDto.Entry> entries = jdbc.query("""
                select id, entry_no, entry_date, source_type, narration, total, status
                from accounting.journal_entries
                where branch_id = :b and source_type in ('OPENING_BALANCES', 'OPENING_TO_CAPITAL', 'OPENING')
                  and reversal_of_id is null
                order by entry_date, id""", p, (rs, i) -> new OpeningStatusDto.Entry(rs.getLong(1), rs.getString(2),
                rs.getDate(3).toLocalDate(), switch (rs.getString(4)) {
                    case "OPENING" -> "Opening stock";
                    case "OPENING_TO_CAPITAL" -> "Moved to capital";
                    default -> "Opening balances";
                }, rs.getString(5), rs.getBigDecimal(6), rs.getString(7)));
        BigDecimal stock = entries.stream().filter(e -> e.kind().equals("Opening stock") && e.status().equals("POSTED"))
                .map(OpeningStatusDto.Entry::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        Account equity = accounts.bySystemKey("OPENING_BALANCE");
        return new OpeningStatusDto(entries, stock, creditBalance(equity.getId(), branch), equity.getId());
    }

    private BigDecimal creditBalance(long accountId, long branch) {
        return jdbc.queryForObject("""
                select coalesce(sum(credit) - sum(debit), 0) from accounting.journal_lines
                where account_id = :a and branch_id = :b""",
                new MapSqlParameterSource("a", accountId).addValue("b", branch), BigDecimal.class);
    }

    private static <T> List<T> nz(List<T> l) {
        return l == null ? List.of() : l;
    }
}
