package com.pos.sales.service;

import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.auth.service.OverrideService;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.core.service.SettingsService;
import com.pos.inventory.service.StockService;
import com.pos.party.repository.CustomerRepository;
import com.pos.sales.dto.request.ReturnRequest;
import com.pos.sales.dto.request.VoidRequest;
import com.pos.sales.dto.response.InvoiceDto;
import com.pos.sales.dto.response.ReturnDto;
import com.pos.sales.entity.CreditNote;
import com.pos.sales.entity.Invoice;
import com.pos.sales.entity.InvoiceLine;
import com.pos.sales.entity.InvoicePayment;
import com.pos.sales.entity.ReturnLine;
import com.pos.sales.entity.SaleReturn;
import com.pos.sales.entity.Shift;
import com.pos.sales.repository.CreditNoteRepository;
import com.pos.sales.repository.InvoiceLineRepository;
import com.pos.sales.repository.InvoicePaymentRepository;
import com.pos.sales.repository.InvoiceRepository;
import com.pos.sales.repository.ReturnLineRepository;
import com.pos.sales.repository.SaleReturnRepository;
import com.pos.sales.repository.ShiftRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns and voids.
 *
 * <p>Return rules: pieces come back at what the customer actually paid for them
 * (their share of the bill's discounts), never more than were sold less earlier
 * returns. Within the return window (setting "sales.return-days") any cashier can
 * take a return; after it, sales.returns.write or a manager's approval is needed.
 * Pieces sold on account and not paid for yet come off the customer's account, never
 * out of the drawer or into a credit note.
 * Stock goes back at the cost it left at, so the Inventory account and stock value
 * stay equal.
 *
 * <p>Void rules: only a whole bill, only while its shift is still open (the cash is
 * still in the drawer), only if nothing was returned from it, and only with
 * sales.invoices.void or a manager's approval. The journal entry is reversed and
 * the stock put back.
 */
@Service
@RequiredArgsConstructor
public class ReturnService {

    static final String RETURN_PERMISSION = "sales.returns.write";
    static final String RETURN_ACTION = "sale.return";
    static final String VOID_PERMISSION = "sales.invoices.void";
    static final String VOID_ACTION = "sale.void";

    private final InvoiceRepository invoices;
    private final InvoiceLineRepository invoiceLines;
    private final InvoicePaymentRepository payments;
    private final SaleReturnRepository returns;
    private final ReturnLineRepository returnLines;
    private final CreditNoteRepository creditNotes;
    private final ShiftRepository shiftRepo;
    private final ShiftService shifts;
    private final StockService stock;
    private final SettingsService settings;
    private final SequenceService sequences;
    private final OverrideService overrides;
    private final AccountService accounts;
    private final JournalService journal;
    private final SalesPosting posting;
    private final SalesQueryService query;
    private final CustomerRepository customers;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate jdbc;
    private final LoyaltyService loyalty;

    @Transactional
    public ReturnDto returnItems(ReturnRequest req) {
        String key = req.idempotencyKey().trim();
        Optional<SaleReturn> again = returns.findByIdempotencyKey(key);
        if (again.isPresent()) return returnDto(again.get().getId());

        CurrentUser user = CurrentUserHolder.require();
        Invoice inv = invoices.lockById(req.invoiceId())
                .orElseThrow(() -> ApiException.notFound("INVOICE_NOT_FOUND", "Bill not found."));
        again = returns.findByIdempotencyKey(key);
        if (again.isPresent()) return returnDto(again.get().getId());
        if (inv.getBranchId() != user.branchId()) {
            throw ApiException.unprocessable("OTHER_BRANCH", "This bill is from another branch; return it there.");
        }
        if (!"POSTED".equals(inv.getStatus())) {
            throw ApiException.conflict("INVOICE_VOIDED", "This bill was voided; nothing can be returned from it.");
        }

        // ---- who may take this return
        String approvedBy = null;
        long days = ChronoUnit.DAYS.between(inv.getInvoiceDate(), LocalDate.now());
        int window = settings.getInt("sales.return-days", 7);
        if (days > window && !user.hasPermission(RETURN_PERMISSION)) {
            if (req.overrideToken() == null || req.overrideToken().isBlank()) {
                throw ApiException.forbidden("RETURN_NEEDS_APPROVAL", "This bill is " + days + " days old; returns are "
                        + "taken within " + window + " days. Ask a manager to approve it.");
            }
            approvedBy = overrides.consume(req.overrideToken(), RETURN_PERMISSION, RETURN_ACTION);
        } else if (days > window) {
            approvedBy = user.username();
        }

        // ---- refund method
        String method = req.refundMethod();
        if ("ACCOUNT".equals(method) && inv.getCustomerId() == null) {
            throw ApiException.badRequest("REFUND_ACCOUNT_NO_CUSTOMER", "This bill had no customer; refund in cash or as a credit note.");
        }
        Shift shift = "CASH".equals(method) ? shifts.requireOpenLocked()
                : shiftRepo.findOpen(user.id(), user.branchId()).orElse(null);

        // ---- what can come back
        Map<Long, InvoiceLine> sold = invoiceLines.findByInvoiceIdOrderByLineNo(inv.getId()).stream()
                .collect(Collectors.toMap(InvoiceLine::getId, Function.identity()));
        Map<Long, List<ReturnLine>> before = returnLines.findByInvoiceLineIdIn(new ArrayList<>(sold.keySet())).stream()
                .collect(Collectors.groupingBy(ReturnLine::getInvoiceLineId));
        Map<Long, Integer> wanted = new LinkedHashMap<>();
        for (ReturnRequest.Line l : req.lines()) wanted.merge(l.invoiceLineId(), l.qty(), Integer::sum);

        record Piece(InvoiceLine line, int qty, BigDecimal lineTotal) {}
        List<Piece> pieces = new ArrayList<>();
        for (Map.Entry<Long, Integer> w : wanted.entrySet()) {
            InvoiceLine line = sold.get(w.getKey());
            if (line == null) throw ApiException.badRequest("LINE_NOT_ON_BILL", "That item is not on this bill.");
            List<ReturnLine> prev = before.getOrDefault(line.getId(), List.of());
            int already = prev.stream().mapToInt(ReturnLine::getQty).sum();
            int left = line.getQty() - already;
            if (w.getValue() > left) {
                throw ApiException.unprocessable("RETURN_TOO_MANY", "Only " + left + " of line " + line.getLineNo()
                        + " can still come back.");
            }
            // Last pieces take whatever is left of the line, so rounding never refunds more than was paid.
            BigDecimal total = w.getValue() == left
                    ? line.getLineTotal().subtract(prev.stream().map(ReturnLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add))
                    : Money.of(line.getLineTotal().multiply(BigDecimal.valueOf(w.getValue()))
                            .divide(BigDecimal.valueOf(line.getQty()), 6, RoundingMode.HALF_UP));
            pieces.add(new Piece(line, w.getValue(), total));
        }

        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal exact = BigDecimal.ZERO;
        for (Piece p : pieces) {
            gross = gross.add(p.line().getUnitPrice().multiply(BigDecimal.valueOf(p.qty())));
            exact = exact.add(p.lineTotal());
        }
        gross = Money.of(gross);
        BigDecimal total = "CASH".equals(method) ? CheckoutService.roundTo(exact, settings.getInt("sales.round-to", 1)) : exact;
        if (total.signum() < 0) total = Money.ZERO;
        if (!"ACCOUNT".equals(method)) checkPaidFor(inv, exact);

        LocalDateTime now = LocalDateTime.now();
        long refundAccount;
        Long noteId = null;
        Long partyCustomer = null;
        switch (method) {
            case "CASH" -> refundAccount = accounts.bySystemKey("CASH").getId();
            case "ACCOUNT" -> {
                refundAccount = accounts.bySystemKey("ACCOUNTS_RECEIVABLE").getId();
                partyCustomer = inv.getCustomerId();
            }
            default -> {
                refundAccount = accounts.bySystemKey("CUSTOMER_CREDIT").getId();
                if (total.signum() > 0) {
                    CreditNote note = new CreditNote();
                    note.setNoteNo(sequences.nextForBranch("CREDIT_NOTE", inv.getBranchId(), "CN"));
                    note.setBranchId(inv.getBranchId());
                    note.setCustomerId(inv.getCustomerId());
                    note.setAmount(total);
                    note.setBalance(total);
                    note.setIssuedAt(now);
                    creditNotes.save(note);
                    noteId = note.getId();
                } else {
                    throw ApiException.unprocessable("NOTHING_TO_CREDIT", "These pieces were free; refund nothing in cash instead.");
                }
            }
        }

        // ---- save
        SaleReturn r = new SaleReturn();
        r.setReturnNo(sequences.nextForBranch("SALE_RETURN", inv.getBranchId(), "RET"));
        r.setIdempotencyKey(key);
        r.setBranchId(inv.getBranchId());
        r.setShiftId(shift == null ? null : shift.getId());
        r.setInvoiceId(inv.getId());
        r.setCustomerId(inv.getCustomerId());
        r.setCreditNoteId(noteId);
        r.setReturnDate(now.toLocalDate());
        r.setReturnedAt(now);
        r.setCashier(user.username());
        r.setGross(gross);
        r.setDiscount(gross.subtract(exact));
        r.setRoundOff(total.subtract(exact));
        r.setTotal(total);
        r.setCostTotal(Money.ZERO);
        r.setRefundMethod(method);
        r.setReason(req.reason().trim());
        r.setApprovedBy(approvedBy);
        returns.save(r);

        // ---- stock back at the cost each line left at
        Map<Long, int[]> qtyByItem = new LinkedHashMap<>();
        Map<Long, BigDecimal> costByItem = new HashMap<>();
        pieces.forEach(p -> {
            qtyByItem.computeIfAbsent(p.line().getVariantId(), k -> new int[1])[0] += p.qty();
            costByItem.putIfAbsent(p.line().getVariantId(), p.line().getUnitCost());
        });
        List<StockService.Applied> applied = stock.apply(r.getBranchId(), qtyByItem.entrySet().stream()
                        .map(e -> new StockService.Change(e.getKey(), e.getValue()[0], costByItem.get(e.getKey()))).toList(),
                "SALE_RETURN", "SALE_RETURN", r.getId(), r.getReturnNo());
        BigDecimal stockValue = applied.stream().map(StockService.Applied::value).reduce(BigDecimal.ZERO, BigDecimal::add);

        int n = 0;
        BigDecimal costTotal = BigDecimal.ZERO;
        for (Piece p : pieces) {
            ReturnLine rl = new ReturnLine();
            rl.setReturnId(r.getId());
            rl.setLineNo(++n);
            rl.setInvoiceLineId(p.line().getId());
            rl.setVariantId(p.line().getVariantId());
            rl.setQty(p.qty());
            rl.setUnitPrice(p.line().getUnitPrice());
            rl.setLineTotal(p.lineTotal());
            rl.setDiscount(p.line().getUnitPrice().multiply(BigDecimal.valueOf(p.qty())).subtract(p.lineTotal()));
            rl.setUnitCost(p.line().getUnitCost());
            rl.setCostTotal(Money.of(p.line().getUnitCost().multiply(BigDecimal.valueOf(p.qty()))));
            costTotal = costTotal.add(rl.getCostTotal());
            returnLines.save(rl);
        }
        r.setCostTotal(costTotal);
        r.setJournalEntryId(posting.saleReturn(r, refundAccount, partyCustomer, stockValue).getId());
        returns.saveAndFlush(r);
        loyalty.recordReturn(inv.getId(), inv.getCustomerId(), inv.getTotal(), total, r.getId());
        audit.record("sale.returned", "return", r.getId(), r.getReason(), Map.of("number", r.getReturnNo(),
                "bill", inv.getInvoiceNo(), "refund", method, "total", total));
        return returnDto(r.getId());
    }

    /**
     * Cash and credit notes give back only money the customer has paid. What is still
     * owed for this bill is its on-account part less returns already taken off the
     * account, but no more than the customer owes in all (payments aren't tied to bills).
     */
    private void checkPaidFor(Invoice inv, BigDecimal refund) {
        if (inv.getCustomerId() == null) return;
        BigDecimal onAccount = payments.findByInvoiceIdOrderByLineNo(inv.getId()).stream()
                .filter(p -> "CREDIT".equals(p.getKind())).map(InvoicePayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (onAccount.signum() == 0) return;
        BigDecimal billLeft = inv.getTotal();
        for (SaleReturn r : returns.findByInvoiceIdOrderById(inv.getId())) {
            billLeft = billLeft.subtract(r.getTotal());
            if ("ACCOUNT".equals(r.getRefundMethod())) onAccount = onAccount.subtract(r.getTotal());
        }
        BigDecimal unpaid = onAccount.min(query.customerBalance(inv.getCustomerId()));
        if (unpaid.signum() <= 0) return;
        BigDecimal paid = billLeft.subtract(unpaid).max(BigDecimal.ZERO);
        if (refund.compareTo(paid) > 0) {
            throw ApiException.unprocessable("REFUND_NOT_PAID", "Rs " + unpaid.toPlainString()
                    + " of this bill is still owed on account. Take the return off the customer's account instead.");
        }
    }

    @Transactional
    public InvoiceDto voidInvoice(long invoiceId, VoidRequest req) {
        CurrentUser user = CurrentUserHolder.require();
        Invoice inv = invoices.lockById(invoiceId)
                .orElseThrow(() -> ApiException.notFound("INVOICE_NOT_FOUND", "Bill not found."));
        if (inv.getBranchId() != user.branchId()) throw ApiException.notFound("INVOICE_NOT_FOUND", "Bill not found.");
        if (!"POSTED".equals(inv.getStatus())) throw ApiException.conflict("ALREADY_VOIDED", "This bill is already voided.");
        Shift shift = shiftRepo.lockById(inv.getShiftId()).orElseThrow();
        if (!Shift.OPEN.equals(shift.getStatus())) {
            throw ApiException.unprocessable("SHIFT_CLOSED", "The shift of this bill is closed; take a return instead.");
        }
        if (!returns.findByInvoiceIdOrderById(inv.getId()).isEmpty()) {
            throw ApiException.unprocessable("HAS_RETURNS", "Items of this bill were already returned; return the rest instead.");
        }
        String approvedBy;
        if (user.hasPermission(VOID_PERMISSION)) {
            approvedBy = user.username();
        } else if (req.overrideToken() == null || req.overrideToken().isBlank()) {
            throw ApiException.forbidden("VOID_NEEDS_APPROVAL", "Voiding a bill needs a manager's approval.");
        } else {
            approvedBy = overrides.consume(req.overrideToken(), VOID_PERMISSION, VOID_ACTION);
        }

        // Stock back exactly as it left (same items, quantities and cost).
        List<StockService.Change> back = jdbc.query("""
                select variant_id, -sum(qty_change) as qty, max(unit_cost) as unit_cost
                from inventory.stock_movements where doc_type = 'SALE' and doc_id = :id
                group by variant_id order by variant_id""", new MapSqlParameterSource("id", inv.getId()),
                (rs, i) -> new StockService.Change(rs.getLong(1), rs.getInt(2), rs.getBigDecimal(3)));
        stock.apply(inv.getBranchId(), back, "SALE_RETURN", "SALE_VOID", inv.getId(), inv.getInvoiceNo());

        // Credit notes spent on the bill get their money back.
        for (InvoicePayment p : payments.findByInvoiceIdOrderByLineNo(inv.getId())) {
            if (p.getCreditNoteId() != null) {
                CreditNote note = creditNotes.lockById(p.getCreditNoteId()).orElseThrow();
                note.setBalance(note.getBalance().add(p.getAmount()));
            }
        }

        String reason = req.reason().trim();
        long reversal = journal.reverse(inv.getJournalEntryId(), "bill " + inv.getInvoiceNo() + " voided: " + reason,
                LocalDate.now()).id();
        inv.setStatus("VOIDED");
        inv.setVoidedAt(LocalDateTime.now());
        inv.setVoidedBy(user.username());
        inv.setVoidApprovedBy(approvedBy);
        inv.setVoidReason(reason);
        inv.setVoidEntryId(reversal);
        invoices.saveAndFlush(inv);
        loyalty.recordVoid(inv.getId(), inv.getCustomerId());
        audit.record("sale.voided", "invoice", inv.getId(), reason, Map.of("number", inv.getInvoiceNo(),
                "total", inv.getTotal(), "approvedBy", approvedBy));
        return query.invoice(inv.getId());
    }

    @Transactional(readOnly = true)
    public ReturnDto returnDto(long id) {
        SaleReturn r = returns.findById(id).orElseThrow(() -> ApiException.notFound("RETURN_NOT_FOUND", "Return not found."));
        Invoice inv = invoices.findById(r.getInvoiceId()).orElseThrow();
        String customer = r.getCustomerId() == null ? null
                : customers.findById(r.getCustomerId()).map(c -> c.getName()).orElse(null);
        String noteNo = r.getCreditNoteId() == null ? null
                : creditNotes.findById(r.getCreditNoteId()).map(CreditNote::getNoteNo).orElse(null);
        List<ReturnDto.Line> lines = jdbc.query("""
                select rl.line_no, v.sku, p.name, v.colour, v.size, rl.qty, rl.unit_price, rl.discount, rl.line_total
                from sales.return_lines rl join catalog.variants v on v.id = rl.variant_id
                join catalog.products p on p.id = v.product_id
                where rl.return_id = :id order by rl.line_no""", new MapSqlParameterSource("id", id), (rs, i) -> {
            String options = String.join(" / ", java.util.stream.Stream.of(rs.getString(4), rs.getString(5))
                    .filter(x -> x != null && !x.isBlank()).toList());
            return new ReturnDto.Line(rs.getInt(1), rs.getString(2),
                    options.isEmpty() ? rs.getString(3) : rs.getString(3) + " — " + options, rs.getInt(6),
                    rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9));
        });
        return new ReturnDto(r.getId(), r.getReturnNo(), inv.getId(), inv.getInvoiceNo(), r.getReturnedAt(), r.getCashier(),
                customer, r.getGross(), r.getDiscount(), r.getRoundOff(), r.getTotal(), r.getRefundMethod(), noteNo,
                r.getReason(), r.getApprovedBy(), lines, query.shop());
    }
}
