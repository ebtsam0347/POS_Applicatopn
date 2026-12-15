package com.pos.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Sign in. branchId is optional: the user's default branch is used when it is left out.")
public record LoginRequest(
        @Schema(example = "admin") @NotBlank @Size(max = 60) String username,
        @NotBlank @Size(max = 72) String password,
        Long branchId) {}
