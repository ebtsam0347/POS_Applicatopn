package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InvoiceSummaryDto(long id, String invoiceNo, LocalDateTime soldAt, String cashier, String customerName,
        int pieces, BigDecimal total, String status, String paidBy) {}
