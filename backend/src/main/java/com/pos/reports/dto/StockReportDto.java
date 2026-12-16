package com.pos.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Stock value by category, and pieces sitting unsold. */
public record StockReportDto(String branchName, BigDecimal totalValue, int totalPieces, List<Category> byCategory,
        int slowDays, List<SlowItem> slowItems) {

    public record Category(String name, int pieces, BigDecimal value, BigDecimal retailValue) {}

    /** lastSold null = never sold in this branch. */
    public record SlowItem(long variantId, String sku, String label, int pieces, BigDecimal value, LocalDate lastSold) {}
}
