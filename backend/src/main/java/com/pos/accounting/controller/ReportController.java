package com.pos.accounting.controller;

import com.pos.accounting.dto.response.LedgerDto;
import com.pos.accounting.dto.response.TrialBalanceDto;
import com.pos.accounting.service.ReportService;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Accounting reports")
@RestController
@RequestMapping("/accounting/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reports;

    @Operation(summary = "Trial balance as of a date (default today)")
    @GetMapping("/trial-balance")
    @RequirePermission("accounting.reports.read")
    public TrialBalanceDto trialBalance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) Long branchId) {
        return reports.trialBalance(asOf == null ? LocalDate.now() : asOf, branchId);
    }

    @Operation(summary = "General ledger of one account with running balance")
    @GetMapping("/ledger/{accountId}")
    @RequirePermission({"accounting.journals.read", "accounting.reports.read"})
    public LedgerDto ledger(@PathVariable long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        LocalDate end = to == null ? LocalDate.now() : to;
        return reports.ledger(accountId, from == null ? end.withDayOfMonth(1) : from, end, branchId);
    }
}
