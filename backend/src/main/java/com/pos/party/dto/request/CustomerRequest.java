package com.pos.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CustomerRequest(
        @NotBlank @Size(max = 120) String name,
        @Schema(example = "0300 1234567") @Size(max = 20) String phone,
        @Email @Size(max = 120) String email,
        @Size(max = 255) String address,
        @DecimalMin("0") BigDecimal creditLimit,
        @Size(max = 500) String notes,
        Boolean active) {}
