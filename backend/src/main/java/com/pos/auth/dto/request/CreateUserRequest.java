package com.pos.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

@Schema(description = "New user. They must change the temporary password at first sign-in.")
public record CreateUserRequest(
        @Schema(example = "ali.raza")
        @Pattern(regexp = "^[a-z0-9._-]{3,60}$", message = "3 to 60 lowercase letters, digits, dot, dash or underscore")
        String username,
        @NotBlank @Size(max = 120) String fullName,
        @NotBlank @Size(max = 72) String temporaryPassword,
        @NotEmpty Set<Long> roleIds,
        Set<Long> branchIds,
        Long defaultBranchId) {}
