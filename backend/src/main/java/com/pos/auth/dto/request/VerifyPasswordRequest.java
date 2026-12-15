package com.pos.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Unlock an idle till screen with the signed-in user's password")
public record VerifyPasswordRequest(@NotBlank @Size(max = 72) String password) {}
