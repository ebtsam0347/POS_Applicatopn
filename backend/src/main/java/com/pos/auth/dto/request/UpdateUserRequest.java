package com.pos.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record UpdateUserRequest(
        @NotBlank @Size(max = 120) String fullName,
        Set<Long> branchIds,
        Long defaultBranchId,
        Boolean enabled) {}
