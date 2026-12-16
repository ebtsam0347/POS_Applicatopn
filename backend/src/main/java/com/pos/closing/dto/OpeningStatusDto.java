package com.pos.closing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Opening entries already posted, and what is left in Opening balance equity. */
public record OpeningStatusDto(List<Entry> entries, BigDecimal openingStockValue, BigDecimal openingEquityBalance,
        long openingEquityAccountId) {

    public record Entry(long journalEntryId, String entryNo, LocalDate date, String kind, String narration,
            BigDecimal total, String status) {}
}
