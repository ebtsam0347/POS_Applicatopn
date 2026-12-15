package com.pos.sales.service;

import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.sales.dto.request.CashMovementRequest;
import com.pos.sales.dto.request.CloseShiftRequest;
import com.pos.sales.dto.request.OpenShiftRequest;
import com.pos.sales.dto.response.CashMovementDto;
import com.pos.sales.dto.response.ShiftDto;
import com.pos.sales.dto.response.ShiftSummaryDto;
import com.pos.sales.entity.CashMovement;
import com.pos.sales.entity.Shift;
import com.pos.sales.repository.CashMovementRepository;
import com.pos.sales.repository.ShiftRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cashier shifts. A shift is opened with the float in the drawer, collects the
 * bills and cash in/out, and is closed with a cash count; the difference is
 * posted to Cash short / Cash over so the Cash account matches the drawer.
 */
@Service
@RequiredArgsConstructor
public class ShiftService {

    private final ShiftRepository shifts;
    private final CashMovementRepository movements;
    private final SequenceService sequences;
    private final AccountService accounts;
    private final SalesPosting posting;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Optional<ShiftDto> current() {
        CurrentUser u = CurrentUserHolder.require();
        return shifts.findOpen(u.id(), u.branchId()).map(ShiftDto::of);
    }

    /** The caller's open shift, locked; selling and cash movements need one. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Shift requireOpenLocked() {
        CurrentUser u = CurrentUserHolder.require();
        return shifts.findOpenForUpdate(u.id(), u.branchId())
                .orElseThrow(() -> ApiException.conflict("SHIFT_NOT_OPEN", "Open a shift before selling."));
    }

    @Transactional
    public ShiftDto open(OpenShiftRequest req) {
        CurrentUser u = CurrentUserHolder.require();
        if (shifts.findOpen(u.id(), u.branchId()).isPresent()) {
            throw ApiException.conflict("SHIFT_ALREADY_OPEN", "You already have an open shift.");
        }
        Shift s = new Shift();
        s.setShiftNo(sequences.nextForBranch("SHIFT", u.branchId(), "SH"));
        s.setBranchId(u.branchId());
        s.setUserId(u.id());
        s.setCashierName(u.fullName());
        s.setOpenedAt(LocalDateTime.now());
        s.setOpeningCash(Money.of(req.openingCash()));
        try {
            shifts.saveAndFlush(s);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("SHIFT_ALREADY_OPEN", "You already have an open shift.");
        }
        audit.record("shift.opened", "shift", s.getId(), null, Map.of("number", s.getShiftNo(), "float", s.getOpeningCash()));
        return ShiftDto.of(s);
    }

    @Transactional(readOnly = true)
    public ShiftSummaryDto summary(long shiftId) {
        Shift s = shifts.findById(shiftId).orElseThrow(() -> ApiException.notFound("SHIFT_NOT_FOUND", "Shift not found."));
        checkAccess(s);
        return summarize(s);
    }

    @Transactional
    public ShiftSummaryDto close(long shiftId, CloseShiftRequest req) {
        Shift s = shifts.lockById(shiftId).orElseThrow(() -> ApiException.notFound("SHIFT_NOT_FOUND", "Shift not found."));
        checkAccess(s);
        if (!Shift.OPEN.equals(s.getStatus())) {
            throw ApiException.conflict("SHIFT_ALREADY_CLOSED", "This shift is already closed.");
        }
        ShiftSummaryDto sum = summarize(s);
        BigDecimal counted = Money.of(req.countedCash());
        BigDecimal diff = counted.subtract(sum.expectedCash());
        s.setStatus(Shift.CLOSED);
        s.setClosedAt(LocalDateTime.now());
        s.setClosedBy(CurrentUserHolder.actor());
        s.setExpectedCash(sum.expectedCash());
        s.setCountedCash(counted);
        s.setDifference(diff);
        s.setCloseNote(blank(req.note()));
        JournalEntry e = posting.cashDifference(LocalDate.now(), s.getBranchId(), s.getId(), s.getShiftNo(), diff);
        if (e != null) s.setJournalEntryId(e.getId());
        shifts.saveAndFlush(s);
        audit.record("shift.closed", "shift", s.getId(), s.getCloseNote(), Map.of("number", s.getShiftNo(),
                "expected", sum.expectedCash(), "counted", counted, "difference", diff));
        return summarize(s);
    }

    @Transactional
    public CashMovementDto cashMovement(CashMovementRequest req) {
        Shift s = requireOpenLocked();
        Account other = accounts.require(req.accountId());
        long cash = accounts.bySystemKey("CASH").getId();
        if (other.getId() == cash) {
            throw ApiException.badRequest("SAME_ACCOUNT", "Pick the account the cash comes from or goes to, not Cash itself.");
        }
        BigDecimal amount = Money.of(req.amount());
        if ("OUT".equals(req.direction())) {
            BigDecimal inDrawer = summarize(s).expectedCash();
            if (amount.compareTo(inDrawer) > 0) {
                throw ApiException.unprocessable("NOT_ENOUGH_CASH",
                        "The drawer should only have Rs " + inDrawer.toPlainString() + ".");
            }
        }
        CashMovement m = new CashMovement();
        m.setMovementNo(sequences.nextForBranch("CASH_MOVEMENT", s.getBranchId(), "CSH"));
        m.setShiftId(s.getId());
        m.setBranchId(s.getBranchId());
        m.setDirection(req.direction());
        m.setAmount(amount);
        m.setAccountId(other.getId());
        m.setReason(req.reason().trim());
        movements.save(m);
        m.setJournalEntryId(posting.cashMovement(LocalDate.now(), s.getBranchId(), m.getId(), m.getMovementNo(),
                req.direction(), amount, other.getId(), m.getReason()).getId());
        audit.record("shift.cash-" + req.direction().toLowerCase(), "cash_movement", m.getId(), m.getReason(),
                Map.of("number", m.getMovementNo(), "amount", amount, "account", other.getName()));
        return new CashMovementDto(m.getId(), m.getMovementNo(), m.getDirection(), m.getAmount(), other.getId(),
                other.getName(), m.getReason(), m.getCreatedAt(), m.getCreatedBy());
    }

    /** Recent shifts of the caller's branch; others' shifts only with sales.shifts.view-all. */
    @Transactional(readOnly = true)
    public List<ShiftDto> recent(int limit) {
        CurrentUser u = CurrentUserHolder.require();
        boolean all = u.hasPermission("sales.shifts.view-all");
        return jdbc.query("""
                select id from sales.shifts where branch_id = :b and (:all or user_id = :u)
                order by opened_at desc limit :limit""",
                new MapSqlParameterSource("b", u.branchId()).addValue("all", all).addValue("u", u.id())
                        .addValue("limit", Math.min(Math.max(limit, 1), 200)),
                (rs, i) -> rs.getLong(1)).stream()
                .map(id -> ShiftDto.of(shifts.findById(id).orElseThrow())).toList();
    }

    ShiftSummaryDto summarize(Shift s) {
        MapSqlParameterSource p = new MapSqlParameterSource("s", s.getId());
        Map<String, Object> t = jdbc.queryForMap("""
                select count(*) as bills, coalesce(sum(gross), 0) as gross, coalesce(sum(discount), 0) as discount,
                       coalesce(sum(total), 0) as total
                from sales.invoices where shift_id = :s and status = 'POSTED'""", p);
        List<ShiftSummaryDto.MethodTotal> byMethod = jdbc.query("""
                select m.code, m.name, m.kind, sum(ip.amount) as amount
                from sales.invoice_payments ip
                join sales.invoices i on i.id = ip.invoice_id and i.shift_id = :s and i.status = 'POSTED'
                join accounting.payment_methods m on m.id = ip.payment_method_id
                group by m.code, m.name, m.kind, m.sort_order order by m.sort_order""", p,
                (rs, i) -> new ShiftSummaryDto.MethodTotal(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getBigDecimal(4)));
        BigDecimal cashSales = byMethod.stream().filter(m -> "CASH".equals(m.kind()))
                .map(ShiftSummaryDto.MethodTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<CashMovementDto> moves = jdbc.query("""
                select c.id, c.movement_no, c.direction, c.amount, a.id, a.name, c.reason, c.created_at, c.created_by
                from sales.cash_movements c join accounting.accounts a on a.id = c.account_id
                where c.shift_id = :s order by c.id""", p,
                (rs, i) -> new CashMovementDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                        rs.getLong(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toLocalDateTime(),
                        rs.getString(9)));
        BigDecimal in = moves.stream().filter(m -> "IN".equals(m.direction())).map(CashMovementDto::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal out = moves.stream().filter(m -> "OUT".equals(m.direction())).map(CashMovementDto::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> other = jdbc.queryForMap("""
                select (select count(*) from sales.invoices where shift_id = :s and status = 'VOIDED') as voided,
                       (select count(*) from sales.returns where shift_id = :s) as returns,
                       (select coalesce(sum(total), 0) from sales.returns where shift_id = :s) as returns_total,
                       (select coalesce(sum(total), 0) from sales.returns where shift_id = :s and refund_method = 'CASH')
                           as cash_refunds,
                       (select coalesce(sum(amount), 0) from sales.customer_receipts where shift_id = :s and kind = 'CASH')
                           as cash_received,
                       (select coalesce(sum(amount), 0) from sales.customer_receipts where shift_id = :s) as received
                """, p);
        BigDecimal cashRefunds = (BigDecimal) other.get("cash_refunds");
        BigDecimal cashReceived = (BigDecimal) other.get("cash_received");
        BigDecimal expected = Money.of(s.getOpeningCash().add(cashSales).add(cashReceived).add(in).subtract(out)
                .subtract(cashRefunds));
        return new ShiftSummaryDto(ShiftDto.of(s), ((Number) t.get("bills")).intValue(), (BigDecimal) t.get("gross"),
                (BigDecimal) t.get("discount"), (BigDecimal) t.get("total"), byMethod, Money.of(cashSales), Money.of(in),
                Money.of(out), expected, moves, ((Number) other.get("voided")).intValue(),
                ((Number) other.get("returns")).intValue(), (BigDecimal) other.get("returns_total"), Money.of(cashRefunds),
                Money.of(cashReceived), (BigDecimal) other.get("received"));
    }

    private void checkAccess(Shift s) {
        CurrentUser u = CurrentUserHolder.require();
        if (s.getUserId() != u.id() && !u.hasPermission("sales.shifts.view-all")) {
            throw ApiException.forbidden("NOT_YOUR_SHIFT", "This is another cashier's shift.");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
