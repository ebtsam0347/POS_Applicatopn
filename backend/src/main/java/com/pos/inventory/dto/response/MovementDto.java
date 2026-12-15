package com.pos.inventory.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MovementDto(LocalDateTime occurredAt, String movementType, String docType, long docId, String docNo,
        int qtyChange, BigDecimal unitCost, BigDecimal value, int qtyAfter, String createdBy) {}
