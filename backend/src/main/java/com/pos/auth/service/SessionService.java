package com.pos.auth.service;

import com.pos.auth.config.AuthProperties;
import com.pos.auth.entity.RefreshToken;
import com.pos.auth.entity.Session;
import com.pos.auth.repository.RefreshTokenRepository;
import com.pos.auth.repository.SessionRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.ClientInfo;
import com.pos.core.service.AuditService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sessions and rotating refresh tokens. Each refresh replaces the token; a
 * replaced token used again means it was stolen, so every session of that user
 * ends (the user simply signs in again).
 */
@Service
@RequiredArgsConstructor
public class SessionService {

    private final SessionRepository sessions;
    private final RefreshTokenRepository tokens;
    private final AuthProperties props;
    private final AuditService audit;

    public record Created(Session session, String refreshToken) {}

    public record Rotated(Session session, String refreshToken) {}

    @Transactional
    public Created create(long userId, long branchId) {
        LocalDateTime now = LocalDateTime.now();
        Session s = new Session();
        s.setUserId(userId);
        s.setBranchId(branchId);
        s.setUserAgent(ClientInfo.userAgent());
        s.setIpAddress(ClientInfo.ip());
        s.setCreatedAt(now);
        s.setLastUsedAt(now);
        s.setExpiresAt(now.plus(props.jwt().refreshTokenTtl()));
        sessions.save(s);
        return new Created(s, issueToken(s.getId(), now));
    }

    /** Runs in its own transaction so a theft-revoke is kept even though the caller gets a 401. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ApiException.class)
    public Rotated rotate(String rawToken) {
        LocalDateTime now = LocalDateTime.now();
        RefreshToken t = tokens.findByTokenHash(Tokens.sha256(rawToken)).orElseThrow(SessionService::invalid);
        Session s = sessions.findById(t.getSessionId()).orElseThrow(SessionService::invalid);
        if (t.getRotatedAt() != null) {
            int n = sessions.revokeAllForUser(s.getUserId(), now, "TOKEN_REUSE");
            audit.record("system", "session.token-reuse", "user", s.getUserId(), null,
                    Map.of("sessionId", s.getId(), "sessionsRevoked", n));
            throw invalid();
        }
        if (!s.isActive(now)) {
            throw invalid();
        }
        t.setRotatedAt(now);
        s.setLastUsedAt(now);
        return new Rotated(s, issueToken(s.getId(), now));
    }

    /** The session a raw refresh token belongs to, if any; used by sign-out. */
    @Transactional(readOnly = true)
    public Session findByToken(String rawToken) {
        return tokens.findByTokenHash(Tokens.sha256(rawToken))
                .flatMap(t -> sessions.findById(t.getSessionId()))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<Session> active(long userId) {
        return sessions.findActiveByUser(userId, LocalDateTime.now());
    }

    @Transactional
    public void revoke(Session s, String reason) {
        if (s.getRevokedAt() == null) {
            s.setRevokedAt(LocalDateTime.now());
            s.setRevokedReason(reason);
            sessions.save(s);
        }
    }

    @Transactional
    public Session require(long sessionId) {
        return sessions.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("SESSION_NOT_FOUND", "Session not found."));
    }

    @Transactional
    public int revokeAll(long userId, String reason) {
        return sessions.revokeAllForUser(userId, LocalDateTime.now(), reason);
    }

    private String issueToken(long sessionId, LocalDateTime now) {
        String raw = Tokens.newToken();
        RefreshToken t = new RefreshToken();
        t.setSessionId(sessionId);
        t.setTokenHash(Tokens.sha256(raw));
        t.setCreatedAt(now);
        tokens.save(t);
        return raw;
    }

    private static ApiException invalid() {
        return ApiException.unauthorized("SESSION_EXPIRED", "Your session has ended. Please sign in again.");
    }
}
