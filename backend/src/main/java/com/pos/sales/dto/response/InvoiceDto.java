package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A bill with everything the receipt needs. */
public record InvoiceDto(long id, String invoiceNo, long branchId, String branchName, long shiftId, LocalDate invoiceDate,
        LocalDateTime soldAt, String cashier, Long customerId, String customerName, String customerPhone, Long salesmanId,
        String salesmanName, String status, BigDecimal gross, BigDecimal discount, BigDecimal roundOff, BigDecimal total,
        BigDecimal tendered, BigDecimal changeDue, String discountApprovedBy, String notes, Long journalEntryId,
        List<Line> lines, List<Payment> payments, Shop shop, LocalDateTime voidedAt, String voidedBy, String voidReason,
        List<ReturnRef> returns, boolean shiftOpen, Loyalty loyalty) {

    /** Points this bill earned and spent, and the customer's balance now (null without a customer). */
    public record Loyalty(int earned, int redeemed, int balance) {}

    /** returnedQty: pieces of this line already brought back. */
    public record Line(long id, int lineNo, long variantId, String sku, String barcode, String label, int qty,
            BigDecimal unitPrice, BigDecimal discount, BigDecimal lineTotal, int returnedQty) {}

    public record ReturnRef(long id, String returnNo, LocalDateTime returnedAt, BigDecimal total, String refundMethod) {}

    public record Payment(String methodCode, String methodName, String kind, BigDecimal amount, String reference) {}

    /** What a printed bill shows about the shop. The logo is read from settings by the page, not sent with every bill. */
    public record Shop(String name, String phone, String address, String footer, String tagline, String taxNo,
            String website, String social, String policy) {}
}
