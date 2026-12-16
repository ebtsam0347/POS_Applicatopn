package com.pos.sales.dto.response;

import java.math.BigDecimal;
import java.util.List;

/** Everything the till screen needs on load. */
public record TillDto(ShiftDto shift, String branchName, List<Method> paymentMethods, List<SalesmanRef> salesmen,
        BigDecimal maxDiscountPercent, int roundTo, boolean canOverrideDiscount, InvoiceDto.Shop shop,
        List<AccountRef> cashAccounts, Loyalty loyalty) {

    /** Points per Rs 100 of a bill; each point is worth pointValue rupees; at least minRedeem at a time. */
    public record Loyalty(boolean enabled, int pointsPer100, int pointValue, int minRedeem) {}

    /** Accounts cash can be paid out to or in from at the drawer: expenses, bank, wallets, owner. */
    public record AccountRef(long id, String code, String name, String type) {}

    public record Method(String code, String name, String kind) {}

    public record SalesmanRef(long id, String name) {}
}
