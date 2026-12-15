package com.pos.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "Only the fields sent change. A new price needs catalog.prices.write and is kept in the price history.")
public record UpdateVariantRequest(
        @DecimalMin("0") BigDecimal price,
        @Size(max = 200) String priceChangeReason,
        @Size(max = 40) String barcode,
        @Min(0) Integer reorderLevel,
        Boolean active) {}
