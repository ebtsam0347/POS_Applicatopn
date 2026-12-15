package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CashMovementDto(long id, String movementNo, String direction, BigDecimal amount, long accountId,
        String accountName, String reason, LocalDateTime createdAt, String createdBy) {}
