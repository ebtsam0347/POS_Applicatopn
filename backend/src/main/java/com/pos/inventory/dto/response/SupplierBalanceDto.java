package com.pos.inventory.dto.response;

import java.math.BigDecimal;

/** What we owe a supplier (positive) or have paid in advance (negative). */
public record SupplierBalanceDto(long supplierId, String name, String phone, BigDecimal balance) {}
