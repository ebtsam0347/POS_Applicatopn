package com.pos.inventory.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** One stock document (purchase, return, adjustment, payment) for lists and detail views. */
public record StockDocDto(long id, String number, String kind, LocalDate date, long branchId, Long supplierId,
        String supplierName, String reference, String notes, BigDecimal total, LocalDate dueDate, Long journalEntryId,
        LocalDateTime createdAt, String createdBy, List<DocLineDto> lines) {}
