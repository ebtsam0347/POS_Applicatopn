package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CreditNoteDto(long id, String noteNo, Long customerId, String customerName, BigDecimal amount,
        BigDecimal balance, LocalDateTime issuedAt) {}
