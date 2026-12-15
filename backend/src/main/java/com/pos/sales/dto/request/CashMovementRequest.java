package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "Cash put into (IN) or taken out of (OUT) the drawer, against another account, "
        + "e.g. OUT to an expense for tea, OUT to Bank for a deposit, IN from Owner's capital for more change.")
public record CashMovementRequest(
        @NotNull @Pattern(regexp = "IN|OUT") String direction,
        @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
        @NotNull Long accountId,
        @NotBlank @Size(max = 200) String reason) {}
