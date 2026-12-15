package com.pos.party.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record SalesmanRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 20) String phone,
        @NotNull Long branchId,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal commissionPercent,
        Boolean active) {}
