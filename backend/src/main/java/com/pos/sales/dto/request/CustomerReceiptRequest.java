package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "A customer pays towards what they owe on account. Cash goes into your drawer.")
public record CustomerReceiptRequest(
        @NotNull Long customerId,
        @NotBlank @Size(max = 20) String methodCode,
        @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
        @Size(max = 60) String reference,
        @Size(max = 300) String notes) {}
