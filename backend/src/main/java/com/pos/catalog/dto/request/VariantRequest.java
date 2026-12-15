package com.pos.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "Add one size/colour. Barcode and SKU are made automatically when left empty.")
public record VariantRequest(
        @Size(max = 20) String size,
        @Size(max = 40) String colour,
        @NotNull @DecimalMin("0") BigDecimal price,
        @Size(max = 40) String barcode,
        @Size(max = 60) String sku,
        @Min(0) Integer reorderLevel) {}
