package com.pos.accounting.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Debit/credit column per account (its net balance) and the two totals, which must be equal. */
public record TrialBalanceDto(LocalDate asOf, Long branchId, List<Row> rows, BigDecimal totalDebit,
        BigDecimal totalCredit, boolean balanced) {

    public record Row(long accountId, String code, String name, String type, BigDecimal debit, BigDecimal credit) {}
}
