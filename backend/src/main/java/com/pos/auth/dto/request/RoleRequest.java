package com.pos.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

@Schema(description = "Create or edit a role. The code can't change after creation.")
public record RoleRequest(
        @Schema(example = "SENIOR_CASHIER")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,39}$", message = "Capital letters, digits and underscore")
        String code,
        @NotBlank @Size(max = 80) String name,
        @NotNull Set<String> permissions) {}
