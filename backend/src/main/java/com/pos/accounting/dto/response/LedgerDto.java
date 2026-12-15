package com.pos.accounting.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Balances are signed by the account's normal side (positive = normal). */
public record LedgerDto(long accountId, String code, String name, String normalSide, LocalDate from, LocalDate to,
        BigDecimal openingBalance, BigDecimal totalDebit, BigDecimal totalCredit, BigDecimal closingBalance,
        List<Row> rows) {

    public record Row(long entryId, String entryNo, LocalDate date, String sourceType, String reference,
            String narration, String memo, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}
}
