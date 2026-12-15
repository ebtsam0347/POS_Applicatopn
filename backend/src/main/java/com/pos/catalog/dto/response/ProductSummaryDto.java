package com.pos.catalog.dto.response;

import java.math.BigDecimal;

public record ProductSummaryDto(long id, String articleCode, String name, String categoryName, String season,
        boolean active, int variantCount, BigDecimal minPrice, BigDecimal maxPrice) {}
