package com.pos.sales.service;

import com.pos.accounting.entity.PaymentMethod;
import com.pos.accounting.service.PaymentMethodService;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.party.entity.Customer;
import com.pos.party.repository.CustomerRepository;
import com.pos.sales.dto.request.CustomerReceiptRequest;
import com.pos.sales.dto.response.CreditNoteDto;
import com.pos.sales.dto.response.CustomerReceiptDto;
import com.pos.sales.entity.CreditNote;
import com.pos.sales.entity.CustomerReceipt;
import com.pos.sales.entity.Shift;
import com.pos.sales.repository.CreditNoteRepository;
import com.pos.sales.repository.CustomerReceiptRepository;
import com.pos.sales.repository.ShiftRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What customers owe on account, payments towards it, and store credit notes. */
@Service
@RequiredArgsConstructor
public class CustomerAccountService {

    private static final Set<String> RECEIPT_KINDS = Set.of("CASH", "CARD", "WALLET", "BANK");

    private final CustomerRepository customers;
    private final CustomerReceiptRepository receipts;
    private final CreditNoteRepository creditNotes;
    private final ShiftRepository shiftRepo;
    private final ShiftService shifts;
    private final PaymentMethodService methods;
    private final SequenceService sequences;
    private final SalesPosting posting;
    private final SalesQueryService query;
    private final AuditService audit;

    public record Balance(long customerId, String name, String phone, BigDecimal owes, BigDecimal creditLimit) {}

    @Transactional(readOnly = true)
    public Balance balance(long customerId) {
        Customer c = customers.findById(customerId)
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "Customer not found."));
        return new Balance(c.getId(), c.getName(), c.getPhone(), query.customerBalance(c.getId()), c.getCreditLimit());
    }

    /**
     * A payment towards what the customer owes. Not more than they owe: an advance
     * would need its own account and is not taken at the till. Cash needs your open shift.
     */
    @Transactional
    public CustomerReceiptDto receive(CustomerReceiptRequest req) {
        CurrentUser user = CurrentUserHolder.require();
        Customer c = customers.findById(req.customerId())
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "Customer not found."));
        PaymentMethod m = methods.requireActive(req.methodCode().trim());
        if (!RECEIPT_KINDS.contains(m.getKind())) {
            throw ApiException.badRequest("METHOD_NOT_FOR_RECEIPTS", m.getName() + " can't be used to pay an account.");
        }
        Shift shift = "CASH".equals(m.getKind()) ? shifts.requireOpenLocked()
                : shiftRepo.findOpen(user.id(), user.branchId()).orElse(null);
        BigDecimal amount = Money.of(req.amount());
        BigDecimal owes = query.customerBalance(c.getId());
        if (amount.compareTo(owes) > 0) {
            throw ApiException.unprocessable("MORE_THAN_OWED", c.getName() + " owes only Rs " + owes.toPlainString() + ".");
        }
        CustomerReceipt r = new CustomerReceipt();
        r.setReceiptNo(sequences.nextForBranch("CUSTOMER_RECEIPT", user.branchId(), "RCP"));
        r.setBranchId(user.branchId());
        r.setShiftId(shift == null ? null : shift.getId());
        r.setCustomerId(c.getId());
        r.setPaymentMethodId(m.getId());
        r.setKind(m.getKind());
        r.setAccountId(m.getAccountId());
        r.setAmount(amount);
        r.setReference(blank(req.reference()));
        r.setNotes(blank(req.notes()));
        r.setReceivedAt(LocalDateTime.now());
        receipts.save(r);
        r.setJournalEntryId(posting.customerReceipt(r, c.getName()).getId());
        receipts.saveAndFlush(r);
        audit.record("customer.payment-received", "customer_receipt", r.getId(), null,
                Map.of("number", r.getReceiptNo(), "customer", c.getName(), "amount", amount, "method", m.getName()));
        return new CustomerReceiptDto(r.getId(), r.getReceiptNo(), c.getId(), c.getName(), m.getName(), amount,
                r.getReference(), r.getReceivedAt(), user.username(), owes.subtract(amount));
    }

    @Transactional(readOnly = true)
    public CreditNoteDto creditNote(String noteNo) {
        CreditNote n = creditNotes.findByNoteNoIgnoreCase(noteNo.trim())
                .orElseThrow(() -> ApiException.notFound("CREDIT_NOTE_NOT_FOUND", "Credit note " + noteNo + " not found."));
        String customer = n.getCustomerId() == null ? null
                : customers.findById(n.getCustomerId()).map(Customer::getName).orElse(null);
        return new CreditNoteDto(n.getId(), n.getNoteNo(), n.getCustomerId(), customer, n.getAmount(), n.getBalance(),
                n.getIssuedAt());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
