package com.pos.inventory.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record SupplierPaymentRequest(
        @NotNull Long supplierId,
        @NotNull LocalDate date,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotNull Long paidFromAccountId,
        @Size(max = 80) String reference,
        @Size(max = 500) String notes) {}
