package com.pos.accounting.dto.response;

import com.pos.accounting.entity.FiscalPeriod;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PeriodDto(long id, int year, int month, LocalDate startDate, LocalDate endDate, String status,
        LocalDateTime closedAt, String closedBy) {

    public static PeriodDto of(FiscalPeriod p) {
        return new PeriodDto(p.getId(), p.getYear(), p.getMonth(), p.getStartDate(), p.getEndDate(), p.getStatus(),
                p.getClosedAt(), p.getClosedBy());
    }
}
