package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** A return with what the return slip needs. */
public record ReturnDto(long id, String returnNo, long invoiceId, String invoiceNo, LocalDateTime returnedAt, String cashier,
        String customerName, BigDecimal gross, BigDecimal discount, BigDecimal roundOff, BigDecimal total,
        String refundMethod, String creditNoteNo, String reason, String approvedBy, List<Line> lines, InvoiceDto.Shop shop) {

    public record Line(int lineNo, String sku, String label, int qty, BigDecimal unitPrice, BigDecimal discount,
            BigDecimal lineTotal) {}
}
