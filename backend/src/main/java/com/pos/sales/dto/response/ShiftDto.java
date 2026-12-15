package com.pos.sales.dto.response;

import com.pos.sales.entity.Shift;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ShiftDto(long id, String shiftNo, long branchId, String cashierName, String status, LocalDateTime openedAt,
        BigDecimal openingCash, LocalDateTime closedAt, String closedBy, BigDecimal expectedCash, BigDecimal countedCash,
        BigDecimal difference, String closeNote) {

    public static ShiftDto of(Shift s) {
        return new ShiftDto(s.getId(), s.getShiftNo(), s.getBranchId(), s.getCashierName(), s.getStatus(), s.getOpenedAt(),
                s.getOpeningCash(), s.getClosedAt(), s.getClosedBy(), s.getExpectedCash(), s.getCountedCash(),
                s.getDifference(), s.getCloseNote());
    }
}
