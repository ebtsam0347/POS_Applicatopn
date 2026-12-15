package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CustomerReceiptDto(long id, String receiptNo, long customerId, String customerName, String methodName,
        BigDecimal amount, String reference, LocalDateTime receivedAt, String receivedBy, BigDecimal stillOwes) {}
