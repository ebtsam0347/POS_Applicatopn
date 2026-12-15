package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "End a shift with the cash counted in the drawer. Any difference is posted as cash short or over.")
public record CloseShiftRequest(
        @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal countedCash,
        @Size(max = 500) String note) {}
