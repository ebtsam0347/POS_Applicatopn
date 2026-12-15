package com.pos.inventory.dto.response;

import java.math.BigDecimal;

public record StockRowDto(long variantId, long productId, String articleCode, String productName, String size,
        String colour, String sku, String barcode, BigDecimal price, int qty, BigDecimal avgCost, BigDecimal value,
        int reorderLevel, boolean low) {}
