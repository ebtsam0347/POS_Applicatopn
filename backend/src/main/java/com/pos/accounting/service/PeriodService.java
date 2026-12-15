package com.pos.accounting.service;

import com.pos.accounting.dto.response.PeriodDto;
import com.pos.accounting.entity.FiscalPeriod;
import com.pos.accounting.repository.FiscalPeriodRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Monthly periods, made on first use. A closed month takes no postings until an admin reopens it. */
@Service
@RequiredArgsConstructor
public class PeriodService {

    private final FiscalPeriodRepository repo;
    private final AuditService audit;

    @Transactional(propagation = Propagation.MANDATORY)
    public FiscalPeriod requireOpen(LocalDate date) {
        FiscalPeriod p = ensure(YearMonth.from(date));
        if (!p.isOpen()) {
            throw ApiException.unprocessable("PERIOD_CLOSED",
                    YearMonth.from(date) + " is closed. Post in an open month or ask the admin to reopen it.");
        }
        return p;
    }

    @Transactional(readOnly = true)
    public List<PeriodDto> list() {
        return repo.findAllByOrderByYearDescMonthDesc().stream().map(PeriodDto::of).toList();
    }

    @Transactional
    public PeriodDto close(int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        if (!ym.atEndOfMonth().isBefore(LocalDate.now())) {
            throw ApiException.unprocessable("PERIOD_NOT_ENDED", "A month can be closed only after it has ended.");
        }
        FiscalPeriod p = ensure(ym);
        if (!p.isOpen()) {
            throw ApiException.conflict("PERIOD_ALREADY_CLOSED", ym + " is already closed.");
        }
        p.setStatus("CLOSED");
        p.setClosedAt(LocalDateTime.now());
        p.setClosedBy(CurrentUserHolder.actor());
        audit.record("period.closed", "period", ym.toString(), null, Map.of());
        return PeriodDto.of(p);
    }

    @Transactional
    public PeriodDto reopen(int year, int month, String reason) {
        YearMonth ym = YearMonth.of(year, month);
        FiscalPeriod p = repo.findByYearAndMonth(year, month)
                .orElseThrow(() -> ApiException.notFound("PERIOD_NOT_FOUND", "No such period."));
        if (p.isOpen()) {
            throw ApiException.conflict("PERIOD_ALREADY_OPEN", ym + " is already open.");
        }
        p.setStatus("OPEN");
        p.setClosedAt(null);
        p.setClosedBy(null);
        audit.record("period.reopened", "period", ym.toString(), reason, Map.of());
        return PeriodDto.of(p);
    }

    private FiscalPeriod ensure(YearMonth ym) {
        return repo.findByYearAndMonth(ym.getYear(), ym.getMonthValue()).orElseGet(() -> {
            FiscalPeriod p = new FiscalPeriod();
            p.setYear(ym.getYear());
            p.setMonth(ym.getMonthValue());
            p.setStartDate(ym.atDay(1));
            p.setEndDate(ym.atEndOfMonth());
            return repo.saveAndFlush(p);
        });
    }
}
