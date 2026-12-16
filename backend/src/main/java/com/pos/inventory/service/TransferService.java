package com.pos.inventory.service;

import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.inventory.dto.TransferDtos.Line;
import com.pos.inventory.dto.TransferDtos.ReceiveLine;
import com.pos.inventory.dto.TransferDtos.ReceiveRequest;
import com.pos.inventory.dto.TransferDtos.SendLine;
import com.pos.inventory.dto.TransferDtos.SendRequest;
import com.pos.inventory.dto.TransferDtos.Transfer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock between branches. Send (at the sending branch): stock out at average cost,
 * Dr Inventory in transit / Cr Inventory. Receive (at the receiving branch): stock in
 * at the same cost, Dr Inventory (and Stock shortage for pieces that never came) /
 * Cr Inventory in transit. Cancel (sender, before it is received): stock back, the
 * send entry reversed.
 */
@Service
@RequiredArgsConstructor
public class TransferService {

    private static final String DOC = "TRANSFER";

    private final NamedParameterJdbcTemplate jdbc;
    private final StockService stock;
    private final VariantInfo variants;
    private final JournalService journal;
    private final AccountService accounts;
    private final SequenceService sequences;
    private final AuditService audit;

    @Transactional
    public Transfer send(SendRequest req) {
        CurrentUser user = CurrentUserHolder.require();
        long from = user.branchId();
        long to = req.toBranchId();
        if (to == from) throw ApiException.badRequest("SAME_BRANCH", "Choose another branch to send to.");
        Boolean active = jdbc.query("select active from core.branches where id = :b", new MapSqlParameterSource("b", to),
                rs -> rs.next() ? rs.getBoolean(1) : null);
        if (!Boolean.TRUE.equals(active)) throw ApiException.badRequest("BRANCH_NOT_FOUND", "That branch is not open.");

        Map<Long, Integer> qty = new LinkedHashMap<>();
        for (SendLine l : req.lines()) qty.merge(l.variantId(), l.qty(), Integer::sum);
        variants.require(new ArrayList<>(qty.keySet()));

        String no = sequences.nextForBranch("TRANSFER", from, "TRF");
        LocalDateTime now = LocalDateTime.now();
        Long id = jdbc.queryForObject("""
                insert into inventory.transfers (transfer_no, from_branch_id, to_branch_id, status, note, value_sent, sent_at, sent_by)
                values (:no, :f, :t, 'SENT', :n, 0, :at, :by) returning id""",
                new MapSqlParameterSource("no", no).addValue("f", from).addValue("t", to).addValue("n", blank(req.note()))
                        .addValue("at", Timestamp.valueOf(now)).addValue("by", user.username()), Long.class);

        List<StockService.Applied> applied = stock.apply(from,
                qty.entrySet().stream().map(e -> new StockService.Change(e.getKey(), -e.getValue(), null)).toList(),
                "TRANSFER_OUT", DOC, id, no);
        BigDecimal value = BigDecimal.ZERO;
        int n = 0;
        for (StockService.Applied a : applied) {
            value = value.add(a.value().negate());
            jdbc.update("""
                    insert into inventory.transfer_lines (transfer_id, line_no, variant_id, qty_sent, unit_cost)
                    values (:t, :n, :v, :q, :c)""", new MapSqlParameterSource("t", id).addValue("n", ++n)
                    .addValue("v", a.variantId()).addValue("q", -a.qtyChange()).addValue("c", a.unitCost().setScale(4, RoundingMode.HALF_UP)));
        }
        Long entry = null;
        if (value.signum() > 0) {
            JournalEntry e = journal.post(new JournalService.PostRequest(LocalDate.now(), from, "TRANSFER_OUT", id, no,
                    "Stock sent to " + branchName(to) + " (" + no + ")",
                    List.of(PostLine.debit(account("INVENTORY_TRANSIT"), value), PostLine.credit(account("INVENTORY"), value)), null));
            entry = e.getId();
        }
        jdbc.update("update inventory.transfers set value_sent = :v, send_journal_id = :j where id = :id",
                new MapSqlParameterSource("v", value).addValue("j", entry).addValue("id", id));
        audit.record("transfer.sent", "transfer", id, null, Map.of("number", no, "to", to, "value", value));
        return get(id);
    }

    @Transactional
    public Transfer receive(long id, ReceiveRequest req) {
        CurrentUser user = CurrentUserHolder.require();
        Map<String, Object> t = lock(id);
        long to = ((Number) t.get("to_branch_id")).longValue();
        if (user.branchId() != to) {
            throw ApiException.forbidden("NOT_RECEIVING_BRANCH", "Switch to " + branchName(to) + " to receive this transfer.");
        }
        if (!"SENT".equals(t.get("status"))) throw ApiException.conflict("NOT_IN_TRANSIT", "This transfer is not waiting to be received.");
        String no = (String) t.get("transfer_no");

        List<Map<String, Object>> lines = lines(id);
        Map<Long, Integer> got = new HashMap<>();
        if (req != null && req.lines() != null) {
            for (ReceiveLine r : req.lines()) got.put(r.lineId(), r.qtyReceived());
        }
        List<StockService.Change> changes = new ArrayList<>();
        BigDecimal valueIn = BigDecimal.ZERO;
        BigDecimal sent = (BigDecimal) t.get("value_sent");
        for (Map<String, Object> l : lines) {
            long lineId = ((Number) l.get("id")).longValue();
            int qtySent = ((Number) l.get("qty_sent")).intValue();
            int qtyIn = got.getOrDefault(lineId, qtySent);
            if (qtyIn < 0 || qtyIn > qtySent) {
                throw ApiException.badRequest("BAD_QTY", "Received can't be more than sent.");
            }
            BigDecimal cost = (BigDecimal) l.get("unit_cost");
            if (qtyIn > 0) {
                changes.add(new StockService.Change(((Number) l.get("variant_id")).longValue(), qtyIn, cost));
                valueIn = valueIn.add(cost.multiply(BigDecimal.valueOf(qtyIn)).setScale(2, RoundingMode.HALF_UP));
            }
            jdbc.update("update inventory.transfer_lines set qty_received = :q where id = :id",
                    new MapSqlParameterSource("q", qtyIn).addValue("id", lineId));
        }
        if (!changes.isEmpty()) stock.apply(to, changes, "TRANSFER_IN", DOC, id, no);
        BigDecimal shortage = sent.subtract(valueIn);
        Long entry = null;
        if (sent.signum() > 0) {
            List<PostLine> post = new ArrayList<>();
            if (valueIn.signum() > 0) post.add(PostLine.debit(account("INVENTORY"), valueIn));
            if (shortage.signum() > 0) post.add(PostLine.debit(account("STOCK_SHORTAGE"), shortage));
            post.add(PostLine.credit(account("INVENTORY_TRANSIT"), sent));
            JournalEntry e = journal.post(new JournalService.PostRequest(LocalDate.now(), to, "TRANSFER_IN", id, no,
                    "Stock received from " + branchName(((Number) t.get("from_branch_id")).longValue()) + " (" + no + ")"
                            + (shortage.signum() > 0 ? "; short pieces written off" : ""), post, null));
            entry = e.getId();
        }
        jdbc.update("""
                update inventory.transfers set status = 'RECEIVED', received_at = now(), received_by = :by, receive_note = :n,
                    value_received = :v, receive_journal_id = :j where id = :id""",
                new MapSqlParameterSource("by", user.username()).addValue("n", req == null ? null : blank(req.note()))
                        .addValue("v", valueIn).addValue("j", entry).addValue("id", id));
        audit.record("transfer.received", "transfer", id, req == null ? null : blank(req.note()),
                Map.of("number", no, "valueIn", valueIn, "shortage", shortage));
        return get(id);
    }

    @Transactional
    public Transfer cancel(long id, String reason) {
        CurrentUser user = CurrentUserHolder.require();
        Map<String, Object> t = lock(id);
        long from = ((Number) t.get("from_branch_id")).longValue();
        if (user.branchId() != from) {
            throw ApiException.forbidden("NOT_SENDING_BRANCH", "Only " + branchName(from) + " can cancel what it sent.");
        }
        if (!"SENT".equals(t.get("status"))) throw ApiException.conflict("NOT_IN_TRANSIT", "Only a transfer still on the way can be cancelled.");
        String no = (String) t.get("transfer_no");
        List<StockService.Change> back = lines(id).stream().map(l -> new StockService.Change(
                ((Number) l.get("variant_id")).longValue(), ((Number) l.get("qty_sent")).intValue(), (BigDecimal) l.get("unit_cost")))
                .toList();
        stock.apply(from, back, "TRANSFER_IN", DOC, id, no + "-X");
        Long reversal = null;
        if (t.get("send_journal_id") != null) {
            reversal = journal.reverse(((Number) t.get("send_journal_id")).longValue(), "transfer " + no + " cancelled: " + reason,
                    LocalDate.now()).id();
        }
        jdbc.update("""
                update inventory.transfers set status = 'CANCELLED', cancelled_at = now(), cancelled_by = :by,
                    receive_note = :r, cancel_journal_id = :j where id = :id""",
                new MapSqlParameterSource("by", user.username()).addValue("r", reason).addValue("j", reversal).addValue("id", id));
        audit.record("transfer.cancelled", "transfer", id, reason, Map.of("number", no));
        return get(id);
    }

    /** direction: IN (to my branch), OUT (from my branch) or ALL (needs branches.all for other branches). */
    @Transactional(readOnly = true)
    public List<Transfer> list(String direction, String status) {
        CurrentUser user = CurrentUserHolder.require();
        MapSqlParameterSource p = new MapSqlParameterSource("b", user.branchId());
        StringBuilder where = new StringBuilder(" where 1 = 1");
        switch (direction == null ? "ALL" : direction) {
            case "IN" -> where.append(" and t.to_branch_id = :b");
            case "OUT" -> where.append(" and t.from_branch_id = :b");
            default -> {
                if (!user.hasPermission("branches.all")) where.append(" and (t.to_branch_id = :b or t.from_branch_id = :b)");
            }
        }
        if (status != null && !status.isBlank()) {
            where.append(" and t.status = :s");
            p.addValue("s", status);
        }
        List<Long> ids = jdbc.queryForList("select t.id from inventory.transfers t" + where + " order by t.sent_at desc, t.id desc limit 200",
                p, Long.class);
        return ids.stream().map(i -> read(i, false)).toList();
    }

    @Transactional(readOnly = true)
    public Transfer get(long id) {
        Transfer t = read(id, true);
        CurrentUser user = CurrentUserHolder.require();
        if (!user.hasPermission("branches.all") && t.fromBranchId() != user.branchId() && t.toBranchId() != user.branchId()) {
            throw ApiException.notFound("TRANSFER_NOT_FOUND", "Transfer not found.");
        }
        return t;
    }

    // ------------------------------------------------------------------ helpers

    private Transfer read(long id, boolean withLines) {
        List<Transfer> r = jdbc.query("""
                select t.*, fb.name as from_name, tb.name as to_name,
                       (select coalesce(sum(qty_sent), 0) from inventory.transfer_lines l where l.transfer_id = t.id) as pieces
                from inventory.transfers t join core.branches fb on fb.id = t.from_branch_id
                join core.branches tb on tb.id = t.to_branch_id where t.id = :id""",
                new MapSqlParameterSource("id", id), (rs, i) -> map(rs, withLines ? lineDtos(id) : List.of()));
        if (r.isEmpty()) throw ApiException.notFound("TRANSFER_NOT_FOUND", "Transfer not found.");
        return r.get(0);
    }

    private static Transfer map(ResultSet rs, List<Line> lines) throws SQLException {
        return new Transfer(rs.getLong("id"), rs.getString("transfer_no"), rs.getLong("from_branch_id"), rs.getString("from_name"),
                rs.getLong("to_branch_id"), rs.getString("to_name"), rs.getString("status"), rs.getString("note"), rs.getInt("pieces"),
                rs.getBigDecimal("value_sent"), rs.getBigDecimal("value_received"), ldt(rs.getTimestamp("sent_at")),
                rs.getString("sent_by"), ldt(rs.getTimestamp("received_at")), rs.getString("received_by"),
                rs.getString("receive_note"), ldt(rs.getTimestamp("cancelled_at")), rs.getString("cancelled_by"), lines);
    }

    private List<Line> lineDtos(long id) {
        return jdbc.query("""
                select l.id, l.line_no, l.variant_id, v.sku, p.name, v.colour, v.size, l.qty_sent, l.qty_received, l.unit_cost
                from inventory.transfer_lines l join catalog.variants v on v.id = l.variant_id
                join catalog.products p on p.id = v.product_id where l.transfer_id = :id order by l.line_no""",
                new MapSqlParameterSource("id", id), (rs, i) -> {
                    String opts = String.join(" / ", java.util.stream.Stream.of(rs.getString(6), rs.getString(7))
                            .filter(x -> x != null && !x.isBlank()).toList());
                    return new Line(rs.getLong(1), rs.getInt(2), rs.getLong(3), rs.getString(4),
                            opts.isEmpty() ? rs.getString(5) : rs.getString(5) + " — " + opts, rs.getInt(8),
                            (Integer) rs.getObject(9, Integer.class), rs.getBigDecimal(10));
                });
    }

    private Map<String, Object> lock(long id) {
        List<Map<String, Object>> r = jdbc.queryForList("select * from inventory.transfers where id = :id for update",
                new MapSqlParameterSource("id", id));
        if (r.isEmpty()) throw ApiException.notFound("TRANSFER_NOT_FOUND", "Transfer not found.");
        return r.get(0);
    }

    private List<Map<String, Object>> lines(long id) {
        return jdbc.queryForList("select * from inventory.transfer_lines where transfer_id = :id order by line_no",
                new MapSqlParameterSource("id", id));
    }

    private long account(String key) {
        return accounts.bySystemKey(key).getId();
    }

    private String branchName(long id) {
        return jdbc.query("select name from core.branches where id = :b", new MapSqlParameterSource("b", id),
                rs -> rs.next() ? rs.getString(1) : "branch " + id);
    }

    private static LocalDateTime ldt(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
