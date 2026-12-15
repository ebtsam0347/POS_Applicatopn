package com.pos.core.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Create or edit a branch. The code can't change after creation.")
public record BranchRequest(
        @Schema(example = "GLB") @Pattern(regexp = "^[A-Z0-9]{2,10}$", message = "2 to 10 capital letters or digits")
        String code,
        @Schema(example = "Gulberg") @NotBlank @Size(max = 100) String name,
        @Size(max = 255) String address,
        @Size(max = 30) String phone,
        Boolean active) {}
