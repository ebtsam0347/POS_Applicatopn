package com.pos.auth.dto.response;

import com.pos.auth.entity.Session;
import java.time.LocalDateTime;

public record SessionDto(long id, long branchId, String userAgent, String ipAddress, LocalDateTime createdAt,
        LocalDateTime lastUsedAt, LocalDateTime expiresAt, boolean current) {

    public static SessionDto of(Session s, long currentSessionId) {
        return new SessionDto(s.getId(), s.getBranchId(), s.getUserAgent(), s.getIpAddress(), s.getCreatedAt(),
                s.getLastUsedAt(), s.getExpiresAt(), s.getId() == currentSessionId);
    }
}
