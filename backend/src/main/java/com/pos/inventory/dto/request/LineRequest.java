package com.pos.inventory.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** One item line. unitCost: purchase price, return price, or (for stock found) its cost. */
public record LineRequest(
        @NotNull Long variantId,
        @NotNull @Min(-100000) @Max(100000) Integer qty,
        @DecimalMin("0") BigDecimal unitCost) {}
