package com.pos.online.service;

import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.online.dto.SettlementDtos.Outstanding;
import com.pos.online.dto.SettlementDtos.OutstandingList;
import com.pos.online.dto.SettlementDtos.SettleRequest;
import com.pos.online.dto.SettlementDtos.Settlement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * Money that comes in later for delivered online orders: a courier remits the cash it
 * collected (less its charges), a gateway pays out card and wallet orders (less its
 * fees). Dr the account it came into, Dr Courier charges or Gateway fees, Cr Courier
 * COD receivable or Payment gateway receivable for the orders' full total.
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    private static final Set<String> NOT_INTO = Set.of("INVENTORY", "INVENTORY_TRANSIT", "ACCOUNTS_RECEIVABLE",
            "COD_RECEIVABLE", "GATEWAY_RECEIVABLE", "CARD_RECEIVABLE", "ACCUMULATED_DEPRECIATION");

    private final NamedParameterJdbcTemplate jdbc;
    private final JournalService journal;
    private final AccountService accounts;
    private final SequenceService sequences;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public OutstandingList outstanding(String kind) {
        String paymentKind = paymentKind(kind);
        List<Outstanding> rows = jdbc.query("""
                select id, order_name, customer_name, city, total, fulfilled_at,
                       (current_date - fulfilled_at::date) as days
                from online.orders where status = 'FULFILLED' and settlement_id is null and payment_kind = :pk
                order by fulfilled_at, id""", new MapSqlParameterSource("pk", paymentKind),
                (rs, i) -> new Outstanding(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                        rs.getTimestamp(6).toLocalDateTime(), rs.getInt(7)));
        BigDecimal total = rows.stream().map(Outstanding::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal old = rows.stream().filter(r -> r.days() > 7).map(Outstanding::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new OutstandingList(kind, rows, total, rows.size(), old);
    }

    @Transactional
    public Settlement settle(SettleRequest req) {
        if (req.date().isAfter(LocalDate.now())) throw ApiException.badRequest("FUTURE_DATE", "The date can't be in the future.");
        String paymentKind = paymentKind(req.kind());
        Account into = accounts.require(req.accountId());
        if (into.getType() != Account.Type.ASSET || !into.isPostable() || !into.isActive()
                || (into.getSystemKey() != null && NOT_INTO.contains(into.getSystemKey()))) {
            throw ApiException.badRequest("BAD_ACCOUNT", "Choose the cash, bank or wallet account the money came into.");
        }
        Set<Long> ids = new HashSet<>(req.orderIds());
        List<Map<String, Object>> orders = jdbc.queryForList("""
                select id, order_name, total, status, settlement_id, payment_kind, branch_id
                from online.orders where id in (:ids) order by id for update""", new MapSqlParameterSource("ids", ids));
        if (orders.size() != ids.size()) throw ApiException.notFound("ORDER_NOT_FOUND", "Some orders were not found.");
        BigDecimal total = BigDecimal.ZERO;
        List<String> bad = new ArrayList<>();
        for (Map<String, Object> o : orders) {
            if (!"FULFILLED".equals(o.get("status")) || o.get("settlement_id") != null || !paymentKind.equals(o.get("payment_kind"))) {
                bad.add((String) o.get("order_name"));
            }
            total = total.add((BigDecimal) o.get("total"));
        }
        if (!bad.isEmpty()) {
            throw ApiException.conflict("NOT_SETTLEABLE", "Already settled, not delivered or the wrong kind: " + String.join(", ", bad) + ".");
        }
        if (req.charges().compareTo(total) > 0) {
            throw ApiException.badRequest("CHARGES_TOO_HIGH", "Charges can't be more than the orders' total.");
        }
        BigDecimal received = total.subtract(req.charges());
        long branch = CurrentUserHolder.require().branchId();
        boolean cod = "COD".equals(paymentKind);
        String no = sequences.nextForBranch("ONLINE_SETTLEMENT", branch, cod ? "COD" : "PAY");

        Long id = jdbc.queryForObject("""
                insert into online.settlements (settlement_no, kind, branch_id, payer, settled_on, account_id, orders_total,
                    charges, received, reference, created_at, created_by)
                values (:no, :k, :b, :p, :d, :a, :t, :c, :r, :ref, :at, :by) returning id""",
                new MapSqlParameterSource("no", no).addValue("k", req.kind()).addValue("b", branch).addValue("p", req.payer().trim())
                        .addValue("d", req.date()).addValue("a", into.getId()).addValue("t", total).addValue("c", req.charges())
                        .addValue("r", received).addValue("ref", blank(req.reference()))
                        .addValue("at", Timestamp.valueOf(LocalDateTime.now())).addValue("by", CurrentUserHolder.actor()), Long.class);

        List<PostLine> lines = new ArrayList<>();
        if (received.signum() > 0) lines.add(PostLine.debit(into.getId(), received));
        if (req.charges().signum() > 0) {
            lines.add(PostLine.debit(accounts.bySystemKey(cod ? "COURIER_CHARGES" : "GATEWAY_FEES").getId(), req.charges()));
        }
        lines.add(PostLine.credit(accounts.bySystemKey(cod ? "COD_RECEIVABLE" : "GATEWAY_RECEIVABLE").getId(), total));
        JournalEntry e = journal.post(new JournalService.PostRequest(req.date(), branch, "ONLINE_SETTLEMENT", id, blank(req.reference()),
                (cod ? "COD remitted by " : "Payout from ") + req.payer().trim() + " for " + orders.size() + " online order(s)", lines, null));
        jdbc.update("update online.settlements set journal_entry_id = :j where id = :id",
                new MapSqlParameterSource("j", e.getId()).addValue("id", id));
        jdbc.update("update online.orders set settlement_id = :s, updated_at = now() where id in (:ids)",
                new MapSqlParameterSource("s", id).addValue("ids", ids));
        audit.record("online.settled", "settlement", id, null, Map.of("no", no, "orders", orders.size(), "total", total));
        return list(null, id).get(0);
    }

    @Transactional(readOnly = true)
    public List<Settlement> list(String kind, Long id) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String where = "";
        if (id != null) {
            where = " where s.id = :id";
            p.addValue("id", id);
        } else if (kind != null && !kind.isBlank()) {
            where = " where s.kind = :k";
            p.addValue("k", kind);
        }
        return jdbc.query("""
                select s.*, a.name as account_name, j.entry_no,
                       (select count(*) from online.orders o where o.settlement_id = s.id) as orders
                from online.settlements s join accounting.accounts a on a.id = s.account_id
                left join accounting.journal_entries j on j.id = s.journal_entry_id""" + where
                + " order by s.settled_on desc, s.id desc limit 200", p,
                (rs, i) -> new Settlement(rs.getLong("id"), rs.getString("settlement_no"), rs.getString("kind"), rs.getString("payer"),
                        rs.getDate("settled_on").toLocalDate(), rs.getString("account_name"), rs.getBigDecimal("orders_total"),
                        rs.getBigDecimal("charges"), rs.getBigDecimal("received"), rs.getString("reference"), rs.getInt("orders"),
                        rs.getString("entry_no"), rs.getString("created_by"), rs.getTimestamp("created_at").toLocalDateTime()));
    }

    private static String paymentKind(String kind) {
        if ("COD".equals(kind)) return "COD";
        if ("GATEWAY".equals(kind)) return "PREPAID";
        throw ApiException.badRequest("BAD_KIND", "Kind must be COD or GATEWAY.");
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
