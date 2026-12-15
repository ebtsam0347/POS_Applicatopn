package com.pos.accounting.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PaymentMethodRequest(@NotBlank @Size(max = 60) String name, @NotNull Long accountId,
        Integer sortOrder, Boolean active) {}
