package com.pos.inventory.dto.response;

import java.math.BigDecimal;

public record DocLineDto(int lineNo, long variantId, String sku, String label, int qty, BigDecimal unitCost,
        BigDecimal total) {}
