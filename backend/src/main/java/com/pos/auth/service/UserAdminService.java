package com.pos.auth.service;

import com.pos.auth.dto.request.CreateUserRequest;
import com.pos.auth.dto.request.ResetPasswordRequest;
import com.pos.auth.dto.request.SetRolesRequest;
import com.pos.auth.dto.request.UpdateUserRequest;
import com.pos.auth.dto.response.UserDto;
import com.pos.auth.entity.Role;
import com.pos.auth.entity.User;
import com.pos.auth.repository.RoleRepository;
import com.pos.auth.repository.UserRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.common.web.PageResponse;
import com.pos.core.repository.BranchRepository;
import com.pos.core.service.AuditService;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User admin. Safety rules: nobody changes their own roles or disables
 * themselves, and the last enabled ADMIN can't be disabled or lose the role.
 * Any change that affects what a user may do signs them out everywhere.
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final BranchRepository branches;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final SessionService sessions;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<UserDto> list(String q, int page, int size) {
        var p = users.search(q == null ? "" : q.trim(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by("fullName")));
        return PageResponse.of(p, UserDto::of);
    }

    @Transactional(readOnly = true)
    public UserDto get(long id) {
        return UserDto.of(require(id));
    }

    @Transactional
    public UserDto create(CreateUserRequest req) {
        CurrentUser me = CurrentUserHolder.require();
        if (!me.hasPermission("auth.roles.assign")) {
            throw ApiException.forbidden("PERMISSION_DENIED", "You can't give roles to users.");
        }
        if (users.findByUsernameIgnoreCase(req.username()).isPresent()) {
            throw ApiException.conflict("USERNAME_TAKEN", "This username is already used.");
        }
        policy.check(req.temporaryPassword(), req.username(), "temporaryPassword");
        User u = new User();
        u.setUsername(req.username());
        u.setFullName(req.fullName().trim());
        u.setPasswordHash(encoder.encode(req.temporaryPassword()));
        u.setMustChangePassword(true);
        u.setRoles(resolveRoles(req.roleIds()));
        applyBranches(u, req.branchIds(), req.defaultBranchId());
        users.save(u);
        audit.record("user.created", "user", u.getId(), null, Map.of("username", u.getUsername(),
                "roles", u.getRoles().stream().map(Role::getCode).sorted().toList()));
        return UserDto.of(u);
    }

    @Transactional
    public UserDto update(long id, UpdateUserRequest req) {
        CurrentUser me = CurrentUserHolder.require();
        User u = require(id);
        Set<Long> beforeBranches = Set.copyOf(u.getBranchIds());
        u.setFullName(req.fullName().trim());
        applyBranches(u, req.branchIds(), req.defaultBranchId());
        boolean signOut = !beforeBranches.equals(u.getBranchIds());
        if (req.enabled() != null && req.enabled() != u.isEnabled()) {
            if (!req.enabled()) {
                if (u.getId() == me.id()) {
                    throw ApiException.conflict("CANNOT_DISABLE_SELF", "You can't disable your own account.");
                }
                if (u.hasRole(CurrentUser.ADMIN_ROLE) && users.countEnabledAdmins() <= 1) {
                    throw ApiException.conflict("LAST_ADMIN", "This is the last active admin; it can't be disabled.");
                }
                signOut = true;
            }
            u.setEnabled(req.enabled());
            audit.record(req.enabled() ? "user.enabled" : "user.disabled", "user", u.getId(), null, Map.of());
        }
        if (signOut) {
            sessions.revokeAll(u.getId(), req.enabled() != null && !req.enabled() ? "USER_DISABLED" : "ACCESS_CHANGED");
        }
        audit.record("user.updated", "user", u.getId(), null,
                Map.of("fullName", u.getFullName(), "branchIds", u.getBranchIds().stream().sorted().toList()));
        return UserDto.of(u);
    }

    @Transactional
    public UserDto setRoles(long id, SetRolesRequest req) {
        CurrentUser me = CurrentUserHolder.require();
        if (id == me.id()) {
            throw ApiException.conflict("CANNOT_CHANGE_OWN_ROLES", "You can't change your own roles.");
        }
        User u = require(id);
        Set<Role> next = resolveRoles(req.roleIds());
        boolean losesAdmin = u.hasRole(CurrentUser.ADMIN_ROLE)
                && next.stream().noneMatch(r -> r.getCode().equals(CurrentUser.ADMIN_ROLE));
        if (losesAdmin && u.isEnabled() && users.countEnabledAdmins() <= 1) {
            throw ApiException.conflict("LAST_ADMIN", "This is the last active admin; it must keep the Admin role.");
        }
        List<String> before = u.getRoles().stream().map(Role::getCode).sorted().toList();
        u.setRoles(next);
        sessions.revokeAll(u.getId(), "ACCESS_CHANGED");
        audit.record("user.roles-changed", "user", u.getId(), null,
                Map.of("before", before, "after", next.stream().map(Role::getCode).sorted().toList()));
        return UserDto.of(u);
    }

    @Transactional
    public void resetPassword(long id, ResetPasswordRequest req) {
        User u = require(id);
        policy.check(req.temporaryPassword(), u.getUsername(), "temporaryPassword");
        u.setPasswordHash(encoder.encode(req.temporaryPassword()));
        u.setMustChangePassword(true);
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        sessions.revokeAll(u.getId(), "PASSWORD_RESET");
        audit.record("user.password-reset", "user", u.getId(), null, Map.of());
    }

    @Transactional
    public UserDto unlock(long id) {
        User u = require(id);
        u.setLockedUntil(null);
        u.setFailedAttempts(0);
        audit.record("user.unlocked", "user", u.getId(), null, Map.of());
        return UserDto.of(u);
    }

    @Transactional(readOnly = true)
    public User require(long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found."));
    }

    private Set<Role> resolveRoles(Set<Long> ids) {
        List<Role> found = roles.findAllById(ids);
        if (found.size() != ids.size()) {
            throw ApiException.badRequest("ROLE_NOT_FOUND", "One of the roles doesn't exist.");
        }
        CurrentUser me = CurrentUserHolder.require();
        if (!me.isAdmin() && found.stream().anyMatch(r -> r.getCode().equals(CurrentUser.ADMIN_ROLE))) {
            throw ApiException.forbidden("ADMIN_ONLY", "Only an admin can give the Admin role.");
        }
        return new HashSet<>(found);
    }

    private void applyBranches(User u, Set<Long> branchIds, Long defaultBranchId) {
        Set<Long> ids = branchIds == null ? Set.of() : branchIds;
        if (!ids.isEmpty() && branches.findAllById(ids).size() != ids.size()) {
            throw ApiException.badRequest("BRANCH_NOT_FOUND", "One of the branches doesn't exist.");
        }
        if (defaultBranchId != null && !ids.contains(defaultBranchId)) {
            throw ApiException.badRequest("DEFAULT_BRANCH_NOT_ASSIGNED",
                    "The default branch must be one of the user's branches.");
        }
        u.getBranchIds().clear();
        u.getBranchIds().addAll(ids);
        u.setDefaultBranchId(defaultBranchId != null ? defaultBranchId
                : ids.size() == 1 ? ids.iterator().next() : null);
    }
}
