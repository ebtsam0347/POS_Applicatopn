package com.pos.inventory.service;

import com.pos.accounting.entity.Account;
import com.pos.accounting.service.AccountService;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.inventory.dto.request.SupplierPaymentRequest;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.entity.SupplierPayment;
import com.pos.inventory.repository.SupplierPaymentRepository;
import com.pos.party.entity.Supplier;
import com.pos.party.repository.SupplierRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Paying a supplier from cash, bank or a wallet. Paying more than owed is allowed (advance). */
@Service
@RequiredArgsConstructor
public class SupplierPaymentService {

    private final SupplierPaymentRepository payments;
    private final SupplierRepository suppliers;
    private final AccountService accounts;
    private final InventoryPosting posting;
    private final SequenceService sequences;
    private final AuditService audit;

    @Transactional
    public StockDocDto pay(SupplierPaymentRequest req) {
        long branch = CurrentUserHolder.require().branchId();
        Supplier s = suppliers.findById(req.supplierId())
                .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
        Account from = accounts.require(req.paidFromAccountId());
        if (!from.isPostable() || !from.isActive() || from.getType() != Account.Type.ASSET
                || "ACCOUNTS_RECEIVABLE".equals(from.getSystemKey()) || "INVENTORY".equals(from.getSystemKey())) {
            throw ApiException.badRequest("PAY_FROM_INVALID", "Pay from a cash, bank or wallet account.");
        }
        SupplierPayment p = new SupplierPayment();
        p.setPaymentNo(sequences.nextForBranch("SUPPLIER_PAYMENT", branch, "SPY"));
        p.setBranchId(branch);
        p.setSupplierId(s.getId());
        p.setPaymentDate(req.date());
        p.setAmount(Money.of(req.amount()));
        p.setPaidFromAccount(from.getId());
        p.setReference(req.reference() == null || req.reference().isBlank() ? null : req.reference().trim());
        p.setNotes(req.notes() == null || req.notes().isBlank() ? null : req.notes().trim());
        payments.save(p);
        p.setJournalEntryId(posting.supplierPayment(req.date(), branch, p.getId(), p.getPaymentNo(), s.getId(), s.getName(),
                p.getAmount(), from.getId(), p.getReference()).getId());
        audit.record("supplier.paid", "supplier-payment", p.getId(), null,
                Map.of("number", p.getPaymentNo(), "supplier", s.getName(), "amount", p.getAmount(), "from", from.getName()));
        return dto(p, s.getName(), from.getName());
    }

    StockDocDto dto(SupplierPayment p, String supplierName, String fromName) {
        return new StockDocDto(p.getId(), p.getPaymentNo(), "SUPPLIER_PAYMENT", p.getPaymentDate(), p.getBranchId(),
                p.getSupplierId(), supplierName, p.getReference(), p.getNotes() == null ? "From " + fromName
                : p.getNotes() + " (from " + fromName + ")", p.getAmount(), null, p.getJournalEntryId(), p.getCreatedAt(),
                p.getCreatedBy(), List.of());
    }
}
