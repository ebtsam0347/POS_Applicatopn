package com.pos.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Sales of one branch between two dates. Net sales = bills (after discounts and
 * rounding) less returns; gross profit = net sales less the cost of the pieces
 * that stayed sold. Voided bills count nowhere.
 */
public record SalesReportDto(LocalDate from, LocalDate to, String branchName, Totals totals, List<Day> daily,
        List<Method> byMethod, List<Hour> byHour, List<Item> topItems, List<Category> byCategory,
        List<Salesman> bySalesman, List<Cashier> byCashier, Online online, List<Channel> channels) {

    public record Totals(int bills, int pieces, BigDecimal gross, BigDecimal discount, BigDecimal billed,
            int returns, BigDecimal returnsTotal, BigDecimal netSales, BigDecimal cost, BigDecimal grossProfit,
            BigDecimal marginPercent, BigDecimal averageBill, int voided, BigDecimal voidedTotal) {}

    /** netSales and grossProfit are the counter's; onlineSales is delivered online orders less returns. */
    public record Day(LocalDate date, int bills, BigDecimal netSales, BigDecimal grossProfit, BigDecimal onlineSales) {}

    /**
     * Online orders delivered (and returned) in the period, by delivery date. netSales
     * leaves out delivery charges, which are shown on their own.
     */
    public record Online(int delivered, int pieces, BigDecimal netSales, BigDecimal shipping, int returned,
            BigDecimal returnsTotal, BigDecimal cost, BigDecimal grossProfit, int open, BigDecimal unpaidCod,
            BigDecimal unpaidGateway) {}

    /** Shop counter and online store side by side. */
    public record Channel(String name, int orders, BigDecimal netSales, BigDecimal grossProfit) {}

    public record Method(String code, String name, BigDecimal amount) {}

    public record Hour(int hour, int bills, BigDecimal sales) {}

    public record Item(long variantId, String sku, String label, int qtySold, int qtyReturned, BigDecimal netSales,
            BigDecimal grossProfit) {}

    public record Category(String name, int pieces, BigDecimal netSales, BigDecimal grossProfit) {}

    public record Salesman(long id, String name, int bills, BigDecimal sales, BigDecimal commission) {}

    public record Cashier(String username, String name, int bills, BigDecimal sales, int voided, int returns,
            BigDecimal returnsTotal, BigDecimal cashDifference) {}
}
