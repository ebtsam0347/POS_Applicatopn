package com.pos.reports.controller;

import com.pos.common.security.RequirePermission;
import com.pos.reports.dto.CustomerOwingDto;
import com.pos.reports.dto.FinancialStatementDto;
import com.pos.reports.dto.SalesReportDto;
import com.pos.reports.dto.StockReportDto;
import com.pos.reports.service.FinancialStatementService;
import com.pos.reports.service.SalesReportService;
import com.pos.reports.service.StockReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Reports")
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportsController {

    private final SalesReportService sales;
    private final FinancialStatementService statements;
    private final StockReportService stock;

    @Operation(summary = "Sales of your branch: totals, by day, hour, payment method, item, category, salesman and cashier")
    @GetMapping("/sales")
    @RequirePermission("reports.sales.read")
    public SalesReportDto sales(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "15") int top) {
        return sales.report(from, to, top);
    }

    @Operation(summary = "Profit and loss between two dates (branchId 0 = all branches, needs branches.all)")
    @GetMapping("/profit-and-loss")
    @RequirePermission("accounting.reports.read")
    public FinancialStatementDto profitAndLoss(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        return statements.profitAndLoss(from, to, branchId);
    }

    @Operation(summary = "Balance sheet on a date (default today)")
    @GetMapping("/balance-sheet")
    @RequirePermission("accounting.reports.read")
    public FinancialStatementDto balanceSheet(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) Long branchId) {
        return statements.balanceSheet(asOf == null ? LocalDate.now() : asOf, branchId);
    }

    @Operation(summary = "Stock value by category and items not sold for a number of days")
    @GetMapping("/stock")
    @RequirePermission("reports.stock.read")
    public StockReportDto stock(@RequestParam(defaultValue = "60") int slowDays) {
        return stock.stock(slowDays);
    }

    @Operation(summary = "Customers who owe on account")
    @GetMapping("/customers-owing")
    @RequirePermission("reports.sales.read")
    public List<CustomerOwingDto> customersOwing() {
        return stock.customersOwing();
    }
}
