package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.util.List;

/** The X report: what a shift has taken so far and how much cash should be in the drawer. */
public record ShiftSummaryDto(ShiftDto shift, int bills, BigDecimal gross, BigDecimal discount, BigDecimal total,
        List<MethodTotal> byMethod, BigDecimal cashSales, BigDecimal cashIn, BigDecimal cashOut, BigDecimal expectedCash,
        List<CashMovementDto> movements, int voided, int returns, BigDecimal returnsTotal, BigDecimal cashRefunds,
        BigDecimal cashReceived, BigDecimal receivedOnAccount) {

    public record MethodTotal(String code, String name, String kind, BigDecimal amount) {}
}
