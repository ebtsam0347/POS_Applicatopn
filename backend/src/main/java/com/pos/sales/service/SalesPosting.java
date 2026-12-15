package com.pos.sales.service;

import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.JournalService.PostLine;
import com.pos.sales.entity.Invoice;
import com.pos.sales.entity.CustomerReceipt;
import com.pos.sales.entity.InvoicePayment;
import com.pos.sales.entity.SaleReturn;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Journal entries for the till, using accounts by system key. */
@Component
@RequiredArgsConstructor
public class SalesPosting {

    private final JournalService journal;
    private final AccountService accounts;

    long account(String key) {
        return accounts.bySystemKey(key).getId();
    }

    /**
     * A bill:
     * <pre>
     *   Dr each payment account (credit sales: Accounts receivable, tagged with the customer)
     *   Dr Discounts allowed            discount
     *   Dr/Cr Rounding difference       round-off
     *      Cr Sales                     gross
     *   Dr Cost of goods sold / Cr Inventory      stock value of the pieces sold
     *   Dr Salesman commission / Cr Commission payable
     * </pre>
     */
    JournalEntry sale(Invoice inv, List<InvoicePayment> payments, BigDecimal stockValue, String customerName) {
        List<PostLine> lines = new ArrayList<>();
        for (InvoicePayment p : payments) {
            boolean credit = "CREDIT".equals(p.getKind());
            lines.add(new PostLine(p.getAccountId(), p.getAmount(), BigDecimal.ZERO, credit ? "CUSTOMER" : null,
                    credit ? inv.getCustomerId() : null, p.getMethodCode()));
        }
        if (inv.getDiscount().signum() > 0) lines.add(PostLine.debit(account("DISCOUNT_ALLOWED"), inv.getDiscount()));
        if (inv.getRoundOff().signum() < 0) lines.add(PostLine.debit(account("ROUND_OFF"), inv.getRoundOff().negate()));
        if (inv.getRoundOff().signum() > 0) lines.add(PostLine.credit(account("ROUND_OFF"), inv.getRoundOff()));
        lines.add(PostLine.credit(account("SALES"), inv.getGross()));
        if (stockValue.signum() > 0) {
            lines.add(PostLine.debit(account("COGS"), stockValue));
            lines.add(PostLine.credit(account("INVENTORY"), stockValue));
        }
        if (inv.getCommission().signum() > 0) {
            lines.add(PostLine.debit(account("COMMISSION_EXPENSE"), inv.getCommission()));
            lines.add(PostLine.credit(account("COMMISSION_PAYABLE"), inv.getCommission()));
        }
        String who = customerName == null ? "" : " to " + customerName;
        return journal.post(new JournalService.PostRequest(inv.getInvoiceDate(), inv.getBranchId(), "SALE", inv.getId(),
                inv.getInvoiceNo(), "Sale " + inv.getInvoiceNo() + who, lines));
    }

    /**
     * A return:
     * <pre>
     *   Dr Sales returns                gross (pieces × price)
     *      Cr Discounts allowed         the discount those pieces had
     *      Cr Cash / Customer credit notes / Accounts receivable (customer)   refund
     *   Dr/Cr Rounding difference       round-off of a cash refund
     *   Dr Inventory / Cr Cost of goods sold      the pieces back at the cost they left at
     * </pre>
     */
    JournalEntry saleReturn(SaleReturn r, long refundAccount, Long customerIdForAccount, BigDecimal stockValue) {
        List<PostLine> lines = new ArrayList<>();
        lines.add(PostLine.debit(account("SALES_RETURNS"), r.getGross()));
        if (r.getDiscount().signum() > 0) lines.add(PostLine.credit(account("DISCOUNT_ALLOWED"), r.getDiscount()));
        if (r.getTotal().signum() > 0) {
            lines.add(new PostLine(refundAccount, BigDecimal.ZERO, r.getTotal(), customerIdForAccount == null ? null : "CUSTOMER",
                    customerIdForAccount, r.getRefundMethod()));
        }
        if (r.getRoundOff().signum() > 0) lines.add(PostLine.debit(account("ROUND_OFF"), r.getRoundOff()));
        if (r.getRoundOff().signum() < 0) lines.add(PostLine.credit(account("ROUND_OFF"), r.getRoundOff().negate()));
        if (stockValue.signum() > 0) {
            lines.add(PostLine.debit(account("INVENTORY"), stockValue));
            lines.add(PostLine.credit(account("COGS"), stockValue));
        }
        return journal.post(new JournalService.PostRequest(r.getReturnDate(), r.getBranchId(), "SALE_RETURN", r.getId(),
                r.getReturnNo(), "Return " + r.getReturnNo() + ": " + r.getReason(), lines));
    }

    /** Customer pays towards their account: Dr the cash/bank/wallet account, Cr Accounts receivable (customer). */
    JournalEntry customerReceipt(CustomerReceipt c, String customerName) {
        return journal.post(new JournalService.PostRequest(c.getReceivedAt().toLocalDate(), c.getBranchId(),
                "CUSTOMER_RECEIPT", c.getId(), c.getReference() == null ? c.getReceiptNo() : c.getReceiptNo() + " / " + c.getReference(),
                "Payment " + c.getReceiptNo() + " from " + customerName, List.of(
                PostLine.debit(c.getAccountId(), c.getAmount()),
                new PostLine(account("ACCOUNTS_RECEIVABLE"), BigDecimal.ZERO, c.getAmount(), "CUSTOMER", c.getCustomerId(),
                        null))));
    }

    /** Drawer cash in/out: IN = Dr Cash / Cr other account; OUT = Dr other account / Cr Cash. */
    JournalEntry cashMovement(LocalDate date, long branchId, long movementId, String no, String direction,
            BigDecimal amount, long otherAccount, String reason) {
        long cash = account("CASH");
        List<PostLine> lines = "IN".equals(direction)
                ? List.of(PostLine.debit(cash, amount), PostLine.credit(otherAccount, amount))
                : List.of(PostLine.debit(otherAccount, amount), PostLine.credit(cash, amount));
        return journal.post(new JournalService.PostRequest(date, branchId, "CASH_" + direction, movementId, no,
                ("IN".equals(direction) ? "Cash into drawer: " : "Cash out of drawer: ") + reason, lines));
    }

    /** Shift close: counted less than expected → Cash short; more → Cash over. Null when it matches. */
    JournalEntry cashDifference(LocalDate date, long branchId, long shiftId, String shiftNo, BigDecimal difference) {
        if (difference.signum() == 0) return null;
        long cash = account("CASH");
        List<PostLine> lines = difference.signum() < 0
                ? List.of(PostLine.debit(account("CASH_SHORT"), difference.negate()), PostLine.credit(cash, difference.negate()))
                : List.of(PostLine.debit(cash, difference), PostLine.credit(account("CASH_OVER"), difference));
        return journal.post(new JournalService.PostRequest(date, branchId, "SHIFT_CLOSE", shiftId, shiftNo,
                (difference.signum() < 0 ? "Cash short at close of " : "Cash over at close of ") + shiftNo, lines));
    }
}
