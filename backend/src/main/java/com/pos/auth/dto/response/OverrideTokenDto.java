package com.pos.auth.dto.response;

import java.time.LocalDateTime;

public record OverrideTokenDto(String overrideToken, String approvedBy, String approvedByName,
        LocalDateTime expiresAt) {}
