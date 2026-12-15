package com.pos.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Access token for the Authorization header. The refresh token travels only in an httpOnly cookie.")
public record AuthResponse(String accessToken, Instant expiresAt, MeDto user) {}
