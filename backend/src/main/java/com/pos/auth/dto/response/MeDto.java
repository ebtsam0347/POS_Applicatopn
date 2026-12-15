package com.pos.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "The signed-in user, their working branch and what they may do")
public record MeDto(long id, String username, String fullName, List<String> roles, List<String> permissions,
        BranchRef branch, List<BranchRef> branches, boolean mustChangePassword) {}
