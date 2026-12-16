package com.pos.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Profit and loss (from–to) or balance sheet (as of "to"). Each section lists its
 * accounts with the amount shown the way an accountant reads it: income and
 * liabilities positive, contra accounts (returns, discounts) negative.
 */
public record FinancialStatementDto(String kind, LocalDate from, LocalDate to, String branchName, List<Section> sections,
        List<Line> results, boolean balanced) {

    public record Section(String key, String title, List<Line> lines, BigDecimal total) {}

    /** accountId is null for computed lines such as "Gross profit". */
    public record Line(Long accountId, String code, String name, BigDecimal amount) {}
}
