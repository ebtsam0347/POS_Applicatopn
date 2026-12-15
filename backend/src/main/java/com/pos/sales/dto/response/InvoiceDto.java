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
        List<Line> lines, List<Payment> payments, Shop shop) {

    public record Line(int lineNo, long variantId, String sku, String barcode, String label, int qty, BigDecimal unitPrice,
            BigDecimal discount, BigDecimal lineTotal) {}

    public record Payment(String methodCode, String methodName, String kind, BigDecimal amount, String reference) {}

    public record Shop(String name, String phone, String address, String footer) {}
}
