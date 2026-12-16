package com.pos.closing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One financial year of one branch. status: OPEN (not ended yet), READY (ended,
 * can be closed), CLOSED. income/expenses/profit are the figures that the closing
 * entry moves (or would move) into Retained earnings.
 */
public record YearDto(String label, LocalDate startDate, LocalDate endDate, String status, BigDecimal income,
        BigDecimal expenses, BigDecimal profit, BigDecimal drawings, Long yearEndId, String journalEntryNo,
        String closedBy, java.time.LocalDateTime closedAt, boolean lastMonthOpen) {}
