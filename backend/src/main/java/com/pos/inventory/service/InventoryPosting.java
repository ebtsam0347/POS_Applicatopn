package com.pos.inventory.service;

import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Builds the journal entries for stock documents, using accounts by system key. */
@Component
@RequiredArgsConstructor
public class InventoryPosting {

    private final JournalService journal;
    private final AccountService accounts;

    long account(String key) {
        return accounts.bySystemKey(key).getId();
    }

    /** Purchase: Dr Inventory, Cr Accounts payable (supplier). */
    JournalEntry purchase(LocalDate date, long branchId, long purchaseId, String no, long supplierId, String supplierName,
            BigDecimal total) {
        return journal.post(new JournalService.PostRequest(date, branchId, "PURCHASE", purchaseId, no,
                "Purchase " + no + " from " + supplierName, List.of(
                PostLine.debit(account("INVENTORY"), total),
                new PostLine(account("ACCOUNTS_PAYABLE"), BigDecimal.ZERO, total, "SUPPLIER", supplierId, null))));
    }

    /**
     * Purchase return: Dr Accounts payable (what the supplier credits us), Cr Inventory
     * (the stock's average-cost value); any difference goes to cost of goods sold.
     */
    JournalEntry purchaseReturn(LocalDate date, long branchId, long returnId, String no, long supplierId,
            String supplierName, BigDecimal supplierCredit, BigDecimal stockValue) {
        List<PostLine> lines = new ArrayList<>();
        lines.add(new PostLine(account("ACCOUNTS_PAYABLE"), supplierCredit, BigDecimal.ZERO, "SUPPLIER", supplierId, null));
        lines.add(PostLine.credit(account("INVENTORY"), stockValue));
        BigDecimal diff = supplierCredit.subtract(stockValue);
        if (diff.signum() > 0) lines.add(PostLine.credit(account("COGS"), diff));
        if (diff.signum() < 0) lines.add(PostLine.debit(account("COGS"), diff.negate()));
        return journal.post(new JournalService.PostRequest(date, branchId, "PURCHASE_RETURN", returnId, no,
                "Return " + no + " to " + supplierName, lines));
    }

    /**
     * Adjustment: stock found → Dr Inventory / Cr Stock excess (opening stock: Cr Opening
     * balance equity); stock missing → Dr Stock shortage / Cr Inventory. Null when the value is zero.
     */
    JournalEntry adjustment(LocalDate date, long branchId, long adjustmentId, String no, String kind, String reason,
            BigDecimal valueIn, BigDecimal valueOut) {
        List<PostLine> lines = new ArrayList<>();
        if (valueIn.signum() > 0) {
            lines.add(PostLine.debit(account("INVENTORY"), valueIn));
            lines.add(PostLine.credit(account("OPENING".equals(kind) ? "OPENING_BALANCE" : "STOCK_EXCESS"), valueIn));
        }
        if (valueOut.signum() > 0) {
            lines.add(PostLine.debit(account("STOCK_SHORTAGE"), valueOut));
            lines.add(PostLine.credit(account("INVENTORY"), valueOut));
        }
        if (lines.isEmpty()) return null;
        return journal.post(new JournalService.PostRequest(date, branchId, "OPENING".equals(kind) ? "OPENING" : "ADJUSTMENT",
                adjustmentId, no, ("OPENING".equals(kind) ? "Opening stock " : "Stock adjustment ") + no + ": " + reason, lines));
    }

    /** Supplier payment: Dr Accounts payable (supplier), Cr the cash/bank account paid from. */
    JournalEntry supplierPayment(LocalDate date, long branchId, long paymentId, String no, long supplierId,
            String supplierName, BigDecimal amount, long paidFrom, String reference) {
        return journal.post(new JournalService.PostRequest(date, branchId, "SUPPLIER_PAYMENT", paymentId,
                reference == null ? no : no + " / " + reference, "Payment " + no + " to " + supplierName, List.of(
                new PostLine(account("ACCOUNTS_PAYABLE"), amount, BigDecimal.ZERO, "SUPPLIER", supplierId, null),
                PostLine.credit(paidFrom, amount))));
    }
}
