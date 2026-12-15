package com.pos.auth.service;

import com.pos.auth.config.AuthProperties;
import com.pos.auth.dto.request.OverrideRequest;
import com.pos.auth.dto.response.OverrideTokenDto;
import com.pos.auth.entity.OverrideToken;
import com.pos.auth.entity.User;
import com.pos.auth.repository.OverrideTokenRepository;
import com.pos.auth.repository.PermissionRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.ClientInfo;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager override at the till. The manager types their own username and
 * password; if they hold the permission, a single-use token valid for 2 minutes
 * is returned. The sales module calls {@link #consume} when it performs the action.
 */
@Service
@RequiredArgsConstructor
public class OverrideService {

    private final AuthService auth;
    private final UserAccess access;
    private final OverrideTokenRepository tokens;
    private final PermissionRepository permissions;
    private final LoginRateLimiter rateLimiter;
    private final AuthProperties props;
    private final AuditService audit;

    @Transactional
    public OverrideTokenDto approve(OverrideRequest req) {
        CurrentUser requester = CurrentUserHolder.require();
        rateLimiter.check(ClientInfo.ip());
        if (!permissions.existsById(req.permission())) {
            throw ApiException.badRequest("PERMISSION_NOT_FOUND", "Unknown permission.");
        }
        User approver = auth.verifyCredentials(req.username(), req.password(), "override");
        boolean allowed = approver.hasRole(CurrentUser.ADMIN_ROLE)
                || access.permissionCodes(approver).contains(req.permission());
        if (!allowed) {
            audit.record(approver.getUsername(), "override.refused", "override", null, null,
                    Map.of("permission", req.permission(), "action", req.action(), "requestedBy", requester.username()));
            throw ApiException.forbidden("APPROVER_NOT_ALLOWED", "This person can't approve this action.");
        }
        String raw = Tokens.newToken();
        LocalDateTime now = LocalDateTime.now();
        OverrideToken t = new OverrideToken();
        t.setTokenHash(Tokens.sha256(raw));
        t.setPermissionCode(req.permission());
        t.setAction(req.action());
        t.setReference(req.reference());
        t.setRequestedBy(requester.username());
        t.setApprovedBy(approver.getUsername());
        t.setCreatedAt(now);
        t.setExpiresAt(now.plus(props.overrideTokenTtl()));
        tokens.save(t);
        audit.record(approver.getUsername(), "override.approved", "override", t.getId(), null,
                Map.of("permission", req.permission(), "action", req.action(),
                        "reference", req.reference() == null ? "" : req.reference(),
                        "requestedBy", requester.username()));
        return new OverrideTokenDto(raw, approver.getUsername(), approver.getFullName(), t.getExpiresAt());
    }

    /**
     * Uses an override token once. Returns the approver's username, which the
     * caller stores on the voided bill, discount or return.
     */
    @Transactional
    public String consume(String rawToken, String permission, String action) {
        OverrideToken t = tokens.findByHashForUpdate(Tokens.sha256(rawToken))
                .orElseThrow(() -> ApiException.forbidden("OVERRIDE_INVALID", "Manager approval is not valid."));
        LocalDateTime now = LocalDateTime.now();
        if (t.getUsedAt() != null) {
            throw ApiException.forbidden("OVERRIDE_USED", "This approval was already used.");
        }
        if (t.getExpiresAt().isBefore(now)) {
            throw ApiException.forbidden("OVERRIDE_EXPIRED", "This approval has expired. Ask again.");
        }
        if (!t.getPermissionCode().equals(permission) || !t.getAction().equals(action)) {
            throw ApiException.forbidden("OVERRIDE_MISMATCH", "This approval was for a different action.");
        }
        t.setUsedAt(now);
        return t.getApprovedBy();
    }
}
