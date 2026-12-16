package com.pos.auth.service;

import com.pos.auth.dto.request.ChangePasswordRequest;
import com.pos.auth.dto.request.LoginRequest;
import com.pos.auth.dto.response.AuthResponse;
import com.pos.auth.dto.response.BranchRef;
import com.pos.auth.dto.response.MeDto;
import com.pos.auth.entity.Session;
import com.pos.auth.entity.User;
import com.pos.auth.jwt.JwtIssuer;
import com.pos.auth.repository.UserRepository;
import com.pos.common.error.ApiException;
import com.pos.common.error.Violation;
import com.pos.common.security.ClientInfo;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.entity.Branch;
import com.pos.core.repository.BranchRepository;
import com.pos.core.service.AuditService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    /** Hash checked when the username doesn't exist, so timing doesn't reveal valid usernames. */
    private static final String DUMMY_HASH = new BCryptPasswordEncoder(12).encode("timing-dummy-password");

    private final UserRepository users;
    private final BranchRepository branches;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final LoginRateLimiter rateLimiter;
    private final LoginFailureRecorder failures;
    private final SessionService sessions;
    private final UserAccess access;
    private final JwtIssuer issuer;
    private final AuditService audit;

    public record Result(AuthResponse body, String refreshToken) {}

    @Transactional
    public Result login(LoginRequest req) {
        rateLimiter.check(ClientInfo.ip());
        User u = verifyCredentials(req.username(), req.password(), "login");
        Branch branch = access.pickBranch(u, req.branchId());
        if (branch == null) {
            audit.record(u.getUsername(), "login.failed", "user", u.getId(), null, Map.of("reason", "NO_BRANCH"));
            throw ApiException.forbidden("NO_BRANCH",
                    req.branchId() == null ? "You are not assigned to any active branch. Ask the admin."
                            : "You can't work in that branch.");
        }
        u.setLastLoginAt(LocalDateTime.now());
        SessionService.Created created = sessions.create(u.getId(), branch.getId());
        audit.record(u.getUsername(), "login.success", "user", u.getId(), null,
                Map.of("sessionId", created.session().getId(), "branch", branch.getCode()));
        return new Result(response(u, created.session()), created.refreshToken());
    }

    @Transactional
    public Result refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw ApiException.unauthorized("SESSION_EXPIRED", "Your session has ended. Please sign in again.");
        }
        SessionService.Rotated rotated = sessions.rotate(rawRefreshToken);
        User u = users.findById(rotated.session().getUserId()).orElseThrow();
        if (!u.isEnabled()) {
            sessions.revoke(rotated.session(), "USER_DISABLED");
            throw ApiException.unauthorized("USER_DISABLED", "This account is disabled.");
        }
        boolean branchStillAllowed = access.allowedBranches(u).stream()
                .anyMatch(b -> b.getId().equals(rotated.session().getBranchId()));
        if (!branchStillAllowed) {
            sessions.revoke(rotated.session(), "BRANCH_REMOVED");
            throw ApiException.unauthorized("SESSION_EXPIRED", "Your branch access changed. Please sign in again.");
        }
        return new Result(response(u, rotated.session()), rotated.refreshToken());
    }

    /**
     * Moves the signed-in user to another of their branches: a new session for that
     * branch replaces the current one (the old refresh token stops working).
     */
    @Transactional
    public Result switchBranch(long branchId, String rawRefreshToken) {
        CurrentUser cu = CurrentUserHolder.require();
        User u = requireUser(cu.id());
        Branch branch = access.pickBranch(u, branchId);
        if (branch == null) throw ApiException.forbidden("NO_BRANCH", "You can't work in that branch.");
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            Session old = sessions.findByToken(rawRefreshToken);
            if (old != null && old.getRevokedAt() == null && old.getUserId().equals(u.getId())) {
                sessions.revoke(old, "BRANCH_SWITCH");
            }
        }
        SessionService.Created created = sessions.create(u.getId(), branch.getId());
        audit.record(u.getUsername(), "branch.switched", "user", u.getId(), null,
                Map.of("from", cu.branchId(), "to", branch.getCode()));
        return new Result(response(u, created.session()), created.refreshToken());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        Session s = sessions.findByToken(rawRefreshToken);
        if (s != null && s.getRevokedAt() == null) {
            sessions.revoke(s, "LOGOUT");
            users.findById(s.getUserId()).ifPresent(u ->
                    audit.record(u.getUsername(), "logout", "user", u.getId(), null, Map.of("sessionId", s.getId())));
        }
    }

    @Transactional(readOnly = true)
    public MeDto me() {
        CurrentUser cu = CurrentUserHolder.require();
        User u = requireUser(cu.id());
        return meDto(u, cu.branchId());
    }

    /** Changes the password and returns a fresh access token without the change-password flag. */
    @Transactional
    public AuthResponse changePassword(ChangePasswordRequest req) {
        CurrentUser cu = CurrentUserHolder.require();
        rateLimiter.check(ClientInfo.ip());
        User u = requireUser(cu.id());
        if (!encoder.matches(req.currentPassword(), u.getPasswordHash())) {
            failures.wrongPassword(u.getId(), "password-change");
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD", "The current password is wrong.",
                    List.of(new Violation("currentPassword", "wrong", "The current password is wrong.")));
        }
        if (encoder.matches(req.newPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("SAME_PASSWORD", "Choose a password different from the current one.");
        }
        policy.check(req.newPassword(), u.getUsername(), "newPassword");
        u.setPasswordHash(encoder.encode(req.newPassword()));
        u.setMustChangePassword(false);
        u.setFailedAttempts(0);
        audit.record("password.changed", "user", u.getId(), null, Map.of());
        Session s = sessions.require(cu.sessionId());
        return response(u, s);
    }

    /** Unlocks an idle till screen; wrong tries count towards the lockout. */
    @Transactional
    public void verifyPassword(String password) {
        CurrentUser cu = CurrentUserHolder.require();
        rateLimiter.check(ClientInfo.ip());
        User u = requireUser(cu.id());
        if (!encoder.matches(password, u.getPasswordHash())) {
            failures.wrongPassword(u.getId(), "unlock");
            throw ApiException.badRequest("WRONG_PASSWORD", "Wrong password.");
        }
        u.setFailedAttempts(0);
    }

    /**
     * Shared by sign-in and manager override: checks lock, enabled and password.
     * Unknown username and wrong password give the same answer.
     */
    @Transactional
    public User verifyCredentials(String username, String password, String context) {
        LocalDateTime now = LocalDateTime.now();
        User u = users.findByUsernameIgnoreCase(username.trim()).orElse(null);
        if (u == null) {
            encoder.matches(password, DUMMY_HASH);
            audit.record(username.trim(), context + ".failed", "user", null, null, Map.of("reason", "UNKNOWN_USER"));
            throw badCredentials();
        }
        if (u.isLocked(now)) {
            audit.record(u.getUsername(), context + ".failed", "user", u.getId(), null, Map.of("reason", "LOCKED"));
            throw ApiException.unauthorized("ACCOUNT_LOCKED",
                    "Too many wrong passwords. This account is locked for a few minutes.");
        }
        if (!encoder.matches(password, u.getPasswordHash())) {
            failures.wrongPassword(u.getId(), context);
            throw badCredentials();
        }
        if (!u.isEnabled()) {
            audit.record(u.getUsername(), context + ".failed", "user", u.getId(), null, Map.of("reason", "DISABLED"));
            throw ApiException.unauthorized("USER_DISABLED", "This account is disabled. Ask the admin.");
        }
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        return u;
    }

    private AuthResponse response(User u, Session s) {
        JwtIssuer.Issued issued = issuer.issue(u.getId(), u.getUsername(), u.getFullName(), s.getId(),
                s.getBranchId(), access.roleCodes(u), access.permissionCodes(u), u.isMustChangePassword());
        return new AuthResponse(issued.token(), issued.expiresAt(), meDto(u, s.getBranchId()));
    }

    private MeDto meDto(User u, long branchId) {
        Branch b = branches.findById(branchId).orElse(null);
        return new MeDto(u.getId(), u.getUsername(), u.getFullName(), access.roleCodes(u), access.permissionCodes(u),
                b == null ? null : BranchRef.of(b),
                access.allowedBranches(u).stream().map(BranchRef::of).toList(),
                u.isMustChangePassword());
    }

    private User requireUser(long id) {
        return users.findById(id).orElseThrow(() ->
                ApiException.unauthorized("UNAUTHENTICATED", "Please sign in."));
    }

    private static ApiException badCredentials() {
        return ApiException.unauthorized("INVALID_CREDENTIALS", "Wrong username or password.");
    }
}
