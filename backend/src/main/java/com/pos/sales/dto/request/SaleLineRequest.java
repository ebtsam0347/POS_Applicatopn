package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

@Schema(description = "One item on the bill at its catalogue price. Discount by amount or by percent, not both.")
public record SaleLineRequest(
        @NotNull Long variantId,
        @Min(1) @Max(10000) int qty,
        @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal discountAmount,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal discountPercent) {}
