package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

@Schema(description = "Start a shift with the cash already in the drawer (the float).")
public record OpenShiftRequest(@NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal openingCash) {}
