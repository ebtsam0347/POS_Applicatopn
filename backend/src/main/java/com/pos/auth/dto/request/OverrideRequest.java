package com.pos.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "A manager approves one action at the till with their own username and password")
public record OverrideRequest(
        @NotBlank @Size(max = 60) String username,
        @NotBlank @Size(max = 72) String password,
        @Schema(example = "sales.invoices.void") @NotBlank @Size(max = 80) String permission,
        @Schema(example = "VOID_INVOICE") @NotBlank @Size(max = 80) String action,
        @Schema(example = "MAIN-000123") @Size(max = 80) String reference) {}
