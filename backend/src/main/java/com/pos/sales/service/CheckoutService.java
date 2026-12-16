package com.pos.sales.service;

import com.pos.accounting.entity.PaymentMethod;
import com.pos.accounting.service.PaymentMethodService;
import com.pos.auth.service.OverrideService;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.core.service.SettingsService;
import com.pos.inventory.service.StockService;
import com.pos.inventory.service.VariantInfo;
import com.pos.party.entity.Customer;
import com.pos.party.entity.Salesman;
import com.pos.party.repository.CustomerRepository;
import com.pos.party.repository.SalesmanRepository;
import com.pos.sales.dto.request.CheckoutRequest;
import com.pos.sales.dto.request.PaymentRequest;
import com.pos.sales.dto.request.SaleLineRequest;
import com.pos.sales.dto.response.InvoiceDto;
import com.pos.sales.entity.CreditNote;
import com.pos.sales.entity.Invoice;
import com.pos.sales.entity.InvoiceLine;
import com.pos.sales.entity.InvoicePayment;
import com.pos.sales.entity.Shift;
import com.pos.sales.repository.CreditNoteRepository;
import com.pos.sales.repository.InvoiceLineRepository;
import com.pos.sales.repository.InvoicePaymentRepository;
import com.pos.sales.repository.InvoiceRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a bill from the till in one transaction: bill, lines, payments, stock out
 * (at average cost) and the journal entry. Either everything is saved or nothing.
 *
 * <p>Rules:
 * <ul>
 *   <li>Items sell at their catalogue price; price cuts are discounts, so they show
 *       in Discounts allowed and in the discount limit.</li>
 *   <li>Discount above the cashier limit (setting) needs sales.discounts.override,
 *       either the cashier's own or a manager's one-time approval token.</li>
 *   <li>The total is rounded to the "sales.round-to" setting (1, 5 or 10 rupees);
 *       the difference goes to the Rounding difference account.</li>
 *   <li>Only cash can give change; card, wallet and credit amounts can't exceed what is due.</li>
 *   <li>Sale on account needs a customer and stays within their credit limit.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class CheckoutService {

    static final String DISCOUNT_PERMISSION = "sales.discounts.override";
    static final String DISCOUNT_ACTION = "sale.discount";
    static final String RESERVED_PERMISSION = "online.orders.write";
    static final String RESERVED_ACTION = "sale.online-reserved";

    private final InvoiceRepository invoices;
    private final InvoiceLineRepository lines;
    private final InvoicePaymentRepository payments;
    private final CreditNoteRepository creditNotes;
    private final ShiftService shifts;
    private final StockService stock;
    private final VariantInfo variants;
    private final PaymentMethodService methods;
    private final CustomerRepository customers;
    private final SalesmanRepository salesmen;
    private final SettingsService settings;
    private final SequenceService sequences;
    private final OverrideService overrides;
    private final SalesPosting posting;
    private final SalesQueryService query;
    private final AuditService audit;
    private final LoyaltyService loyalty;
    private final com.pos.online.service.OnlineReservations reservations;

    private record Priced(SaleLineRequest req, VariantInfo.Info item, BigDecimal gross, BigDecimal lineDiscount) {}

    private record Paid(PaymentMethod method, BigDecimal amount, String reference, CreditNote note) {}

    /** When an offline sale happened: no later than now, and at most a week ago. */
    private static LocalDateTime offlineTime(CheckoutRequest req) {
        if (req.offlineAt() == null) return null;
        LocalDateTime at = req.offlineAt();
        LocalDateTime now = LocalDateTime.now();
        if (at.isAfter(now.plusMinutes(5)) || at.isBefore(now.minusDays(7))) {
            throw ApiException.badRequest("OFFLINE_TOO_OLD", "An offline sale must be sent within a week of being made.");
        }
        if (req.redeemPoints() != null && req.redeemPoints() > 0) {
            throw ApiException.badRequest("OFFLINE_POINTS", "Points can't be used on a sale made offline.");
        }
        return at.isAfter(now) ? now : at;
    }

    private static String cut(String s, int n) {
        return s.length() > n ? s.substring(0, n) : s;
    }

    @Transactional
    public InvoiceDto checkout(CheckoutRequest req) {
        String key = req.idempotencyKey().trim();
        Optional<Invoice> again = invoices.findByIdempotencyKey(key);
        if (again.isPresent()) return query.invoice(again.get().getId());

        CurrentUser user = CurrentUserHolder.require();
        LocalDateTime offlineAt = offlineTime(req);
        Shift shift = shifts.requireOpenLocked();
        // The lock waited for any request with the same key; look again before selling.
        again = invoices.findByIdempotencyKey(key);
        if (again.isPresent()) return query.invoice(again.get().getId());

        Customer customer = req.customerId() == null ? null : customers.findById(req.customerId())
                .filter(Customer::isActive)
                .orElseThrow(() -> ApiException.badRequest("CUSTOMER_NOT_FOUND", "Customer not found."));
        Salesman salesman = req.salesmanId() == null ? null : salesmen.findById(req.salesmanId())
                .filter(Salesman::isActive)
                .orElseThrow(() -> ApiException.badRequest("SALESMAN_NOT_FOUND", "Salesman not found."));

        // ---- price the lines
        Map<Long, VariantInfo.Info> items = variants.require(req.lines().stream().map(SaleLineRequest::variantId).toList());
        List<Priced> priced = new ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal lineDiscounts = BigDecimal.ZERO;
        for (SaleLineRequest l : req.lines()) {
            VariantInfo.Info item = items.get(l.variantId());
            if (!item.active()) {
                throw ApiException.unprocessable("ITEM_INACTIVE", item.label() + " is switched off and can't be sold.");
            }
            BigDecimal lineGross = Money.of(item.price().multiply(BigDecimal.valueOf(l.qty())));
            BigDecimal d = discount(l.discountAmount(), l.discountPercent(), lineGross, item.label());
            priced.add(new Priced(l, item, lineGross, d));
            gross = gross.add(lineGross);
            lineDiscounts = lineDiscounts.add(d);
        }
        BigDecimal afterLines = gross.subtract(lineDiscounts);
        BigDecimal billDiscount = discount(req.billDiscountAmount(), req.billDiscountPercent(), afterLines, "the bill");
        // Points spent are a bill discount too, but they don't count against the cashier's limit.
        int redeemPoints = req.redeemPoints() == null ? 0 : req.redeemPoints();
        BigDecimal pointsValue = loyalty.redeemValue(customer == null ? null : customer.getId(), redeemPoints);
        if (pointsValue.compareTo(afterLines.subtract(billDiscount)) > 0) {
            throw ApiException.unprocessable("LOYALTY_TOO_MUCH", "The points are worth more than the bill; use fewer.");
        }
        BigDecimal limitedDiscount = lineDiscounts.add(billDiscount);
        billDiscount = billDiscount.add(pointsValue);
        BigDecimal discount = lineDiscounts.add(billDiscount);
        BigDecimal exact = gross.subtract(discount);
        BigDecimal total = roundTo(exact, settings.getInt("sales.round-to", 1));
        BigDecimal roundOff = total.subtract(exact);

        // ---- discount limit
        String approvedBy = null;
        if (limitedDiscount.signum() > 0 && gross.signum() > 0) {
            BigDecimal percent = limitedDiscount.multiply(BigDecimal.valueOf(100)).divide(gross, 2, RoundingMode.HALF_UP);
            BigDecimal max = BigDecimal.valueOf(settings.getInt("sales.cashier-max-discount-percent", 10));
            if (percent.compareTo(max) > 0 && !user.hasPermission(DISCOUNT_PERMISSION)) {
                if (req.overrideToken() == null || req.overrideToken().isBlank()) {
                    throw ApiException.forbidden("DISCOUNT_NEEDS_APPROVAL", "A discount of " + percent.stripTrailingZeros()
                            .toPlainString() + "% is above your limit of " + max + "%. Ask a manager to approve it.");
                }
                approvedBy = overrides.consume(req.overrideToken(), DISCOUNT_PERMISSION, DISCOUNT_ACTION);
            } else if (percent.compareTo(max) > 0) {
                approvedBy = user.username();
            }
        }

        // ---- payments
        List<Paid> paid = new ArrayList<>();
        Map<Long, BigDecimal> noteUse = new LinkedHashMap<>();
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal nonCash = BigDecimal.ZERO;
        BigDecimal onAccount = BigDecimal.ZERO;
        for (PaymentRequest p : req.payments()) {
            PaymentMethod m = methods.requireActive(p.methodCode().trim());
            if (offlineAt != null && ("STORE_CREDIT".equals(m.getKind()) || "CREDIT".equals(m.getKind()))) {
                throw ApiException.badRequest("OFFLINE_PAYMENT", "A sale made offline can be paid only in cash, card or wallet.");
            }
            BigDecimal amount = Money.of(p.amount());
            CreditNote note = null;
            switch (m.getKind()) {
                case "STORE_CREDIT" -> {
                    String no = blank(p.reference());
                    if (no == null) throw ApiException.badRequest("CREDIT_NOTE_REQUIRED", "Enter the credit note number.");
                    note = creditNotes.lockByNo(no)
                            .orElseThrow(() -> ApiException.badRequest("CREDIT_NOTE_NOT_FOUND", "Credit note " + no + " not found."));
                    BigDecimal left = note.getBalance().subtract(noteUse.getOrDefault(note.getId(), BigDecimal.ZERO));
                    noteUse.merge(note.getId(), amount, BigDecimal::add);
                    if (left.compareTo(amount) < 0) {
                        throw ApiException.unprocessable("CREDIT_NOTE_BALANCE", "Credit note " + note.getNoteNo()
                                + " has only Rs " + left.toPlainString() + " left.");
                    }
                }
                case "CREDIT" -> {
                    if (customer == null) {
                        throw ApiException.badRequest("CUSTOMER_REQUIRED", "Pick the customer to sell on account.");
                    }
                    onAccount = onAccount.add(amount);
                }
                default -> { }
            }
            if ("CASH".equals(m.getKind())) cash = cash.add(amount); else nonCash = nonCash.add(amount);
            paid.add(new Paid(m, amount, note != null ? note.getNoteNo() : blank(p.reference()), note));
        }
        BigDecimal tendered = cash.add(nonCash);
        if (tendered.compareTo(total) < 0) {
            throw ApiException.unprocessable("PAYMENT_SHORT", "Rs " + total.subtract(tendered).toPlainString()
                    + " is still due.");
        }
        if (nonCash.compareTo(total) > 0) {
            throw ApiException.unprocessable("PAYMENT_OVER", "Card, wallet and credit can't be more than the total; "
                    + "only cash gives change.");
        }
        BigDecimal change = tendered.subtract(total);
        if (onAccount.signum() > 0) checkCreditLimit(customer, onAccount);

        // ---- pieces held for online orders stay for them unless a manager says so
        Map<Long, Integer> wanted = new LinkedHashMap<>();
        priced.forEach(p -> wanted.merge(p.item().variantId(), p.req().qty(), Integer::sum));
        Map<Long, Integer> held = reservations.reserved(shift.getBranchId(), wanted.keySet());
        List<String> short_ = new ArrayList<>();
        for (Map.Entry<Long, Integer> w : wanted.entrySet()) {
            int h = held.getOrDefault(w.getKey(), 0);
            if (h > 0 && stock.peek(shift.getBranchId(), w.getKey()).qty() - w.getValue() < h) {
                short_.add(items.get(w.getKey()).label() + " (" + h + " held)");
            }
        }
        // An offline sale has already left the shop; it goes in as it happened.
        if (!short_.isEmpty() && offlineAt == null && !user.hasPermission(RESERVED_PERMISSION)) {
            if (req.reservedOverrideToken() == null || req.reservedOverrideToken().isBlank()) {
                throw ApiException.conflict("ONLINE_RESERVED", "Held for online orders not yet packed: "
                        + String.join(", ", short_) + ". A manager can allow selling them here.");
            }
            overrides.consume(req.reservedOverrideToken(), RESERVED_PERMISSION, RESERVED_ACTION);
        }

        // ---- save the bill
        Invoice inv = new Invoice();
        inv.setInvoiceNo(sequences.nextForBranch("SALE", shift.getBranchId(), "INV"));
        inv.setIdempotencyKey(key);
        inv.setBranchId(shift.getBranchId());
        inv.setShiftId(shift.getId());
        LocalDateTime now = offlineAt != null ? offlineAt : LocalDateTime.now();
        inv.setInvoiceDate(now.toLocalDate());
        inv.setSoldAt(now);
        inv.setCashier(user.username());
        inv.setCustomerId(customer == null ? null : customer.getId());
        inv.setSalesmanId(salesman == null ? null : salesman.getId());
        inv.setGross(gross);
        inv.setDiscount(discount);
        inv.setRoundOff(roundOff);
        inv.setTotal(total);
        inv.setTendered(tendered);
        inv.setChangeDue(change);
        inv.setCostTotal(Money.ZERO);
        inv.setCommission(salesman == null ? Money.ZERO
                : Money.of(total.multiply(salesman.getCommissionPercent()).divide(BigDecimal.valueOf(100), 2,
                        RoundingMode.HALF_UP)));
        inv.setDiscountApprovedBy(approvedBy);
        inv.setNotes(offlineAt == null ? blank(req.notes())
                : cut(("Sold offline" + (blank(req.offlineRef()) == null ? "" : " as " + req.offlineRef().trim())
                        + (blank(req.notes()) == null ? "" : ". " + req.notes().trim())), 500));
        invoices.save(inv);

        // ---- stock out at average cost, one change per item
        Map<Long, Integer> qtyByItem = new LinkedHashMap<>();
        priced.forEach(p -> qtyByItem.merge(p.item().variantId(), p.req().qty(), Integer::sum));
        List<StockService.Applied> applied = stock.apply(inv.getBranchId(),
                qtyByItem.entrySet().stream().map(e -> new StockService.Change(e.getKey(), -e.getValue(), null)).toList(),
                "SALE", "SALE", inv.getId(), inv.getInvoiceNo(), offlineAt != null);
        Map<Long, BigDecimal> unitCost = new LinkedHashMap<>();
        BigDecimal stockValue = BigDecimal.ZERO;
        for (StockService.Applied a : applied) {
            unitCost.put(a.variantId(), a.unitCost());
            stockValue = stockValue.add(a.value().negate());
        }

        // ---- lines: share the bill discount by line value, the last line takes the remainder
        BigDecimal billLeft = billDiscount;
        BigDecimal costTotal = BigDecimal.ZERO;
        for (int i = 0; i < priced.size(); i++) {
            Priced p = priced.get(i);
            BigDecimal net = p.gross().subtract(p.lineDiscount());
            BigDecimal share;
            if (i == priced.size() - 1) {
                share = billLeft;
            } else {
                share = afterLines.signum() == 0 ? BigDecimal.ZERO
                        : Money.of(billDiscount.multiply(net).divide(afterLines, 6, RoundingMode.HALF_UP)).min(net).min(billLeft);
                billLeft = billLeft.subtract(share);
            }
            InvoiceLine line = new InvoiceLine();
            line.setInvoiceId(inv.getId());
            line.setLineNo(i + 1);
            line.setVariantId(p.item().variantId());
            line.setQty(p.req().qty());
            line.setUnitPrice(p.item().price());
            line.setDiscount(p.lineDiscount().add(share));
            line.setLineTotal(p.gross().subtract(line.getDiscount()));
            BigDecimal uc = unitCost.getOrDefault(p.item().variantId(), BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP);
            line.setUnitCost(uc);
            line.setCostTotal(Money.of(uc.multiply(BigDecimal.valueOf(p.req().qty()))));
            costTotal = costTotal.add(line.getCostTotal());
            lines.save(line);
        }
        inv.setCostTotal(costTotal);

        // ---- payments: cash keeps only what stays in the drawer
        BigDecimal changeLeft = change;
        List<InvoicePayment> saved = new ArrayList<>();
        int n = 0;
        for (Paid p : paid) {
            BigDecimal amount = p.amount();
            if ("CASH".equals(p.method().getKind()) && changeLeft.signum() > 0) {
                BigDecimal back = changeLeft.min(amount);
                amount = amount.subtract(back);
                changeLeft = changeLeft.subtract(back);
            }
            if (amount.signum() == 0) continue;
            InvoicePayment ip = new InvoicePayment();
            ip.setInvoiceId(inv.getId());
            ip.setLineNo(++n);
            ip.setPaymentMethodId(p.method().getId());
            ip.setMethodCode(p.method().getCode());
            ip.setKind(p.method().getKind());
            ip.setAccountId(p.method().getAccountId());
            ip.setAmount(amount);
            ip.setReference(p.reference());
            if (p.note() != null) {
                p.note().setBalance(p.note().getBalance().subtract(amount));
                ip.setCreditNoteId(p.note().getId());
            }
            payments.save(ip);
            saved.add(ip);
        }

        inv.setJournalEntryId(posting.sale(inv, saved, stockValue, customer == null ? null : customer.getName()).getId());
        invoices.saveAndFlush(inv);
        loyalty.recordSale(inv.getId(), inv.getCustomerId(), total, redeemPoints);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("number", inv.getInvoiceNo());
        details.put("total", total);
        details.put("discount", discount);
        if (approvedBy != null) details.put("discountApprovedBy", approvedBy);
        if (redeemPoints > 0) details.put("pointsRedeemed", redeemPoints);
        if (!short_.isEmpty()) details.put("soldOnlineReserved", String.join(", ", short_));
        audit.record("sale.posted", "invoice", inv.getId(), null, details);
        return query.invoice(inv.getId());
    }

    /** Amount or percent of base, 2 decimals, not more than base. */
    private static BigDecimal discount(BigDecimal amount, BigDecimal percent, BigDecimal base, String what) {
        boolean hasAmount = amount != null && amount.signum() > 0;
        boolean hasPercent = percent != null && percent.signum() > 0;
        if (hasAmount && hasPercent) {
            throw ApiException.badRequest("DISCOUNT_TWO_WAYS", "Give the discount on " + what + " as an amount or a percent, not both.");
        }
        BigDecimal d = hasAmount ? Money.of(amount)
                : hasPercent ? Money.of(base.multiply(percent).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP))
                : Money.ZERO;
        if (d.compareTo(base) > 0) {
            throw ApiException.badRequest("DISCOUNT_TOO_BIG", "The discount on " + what + " is more than its price.");
        }
        return d;
    }

    static BigDecimal roundTo(BigDecimal exact, int step) {
        BigDecimal s = BigDecimal.valueOf(step <= 0 ? 1 : step);
        return exact.divide(s, 0, RoundingMode.HALF_UP).multiply(s).setScale(2, RoundingMode.UNNECESSARY);
    }

    private void checkCreditLimit(Customer c, BigDecimal onAccount) {
        BigDecimal owing = query.customerBalance(c.getId());
        BigDecimal limit = c.getCreditLimit() == null ? BigDecimal.ZERO : c.getCreditLimit();
        if (owing.add(onAccount).compareTo(limit) > 0) {
            throw ApiException.unprocessable("CREDIT_LIMIT", c.getName() + " already owes Rs " + owing.toPlainString()
                    + "; the credit limit is Rs " + limit.toPlainString() + ".");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
