package com.pos.auth.service;

import com.pos.auth.dto.request.RoleRequest;
import com.pos.auth.dto.response.PermissionDto;
import com.pos.auth.dto.response.RoleDto;
import com.pos.auth.entity.Permission;
import com.pos.auth.entity.Role;
import com.pos.auth.repository.PermissionRepository;
import com.pos.auth.repository.RoleRepository;
import com.pos.auth.repository.UserRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles are bundles of permissions. ADMIN is fixed; other system roles can be edited but not deleted. */
@Service
@RequiredArgsConstructor
public class RoleAdminService {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final UserRepository users;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<RoleDto> list() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : roles.countUsersPerRole()) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return roles.findAllByOrderBySystemDescNameAsc().stream()
                .map(r -> RoleDto.of(r, counts.getOrDefault(r.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PermissionDto> catalog() {
        return permissions.findAllByOrderByModuleAscCodeAsc().stream().map(PermissionDto::of).toList();
    }

    @Transactional
    public RoleDto create(RoleRequest req) {
        if (req.code() == null) {
            throw ApiException.badRequest("ROLE_CODE_REQUIRED", "A role code is required.");
        }
        if (roles.existsByCode(req.code())) {
            throw ApiException.conflict("ROLE_CODE_TAKEN", "Another role already uses this code.");
        }
        Role r = new Role();
        r.setCode(req.code());
        r.setName(req.name().trim());
        r.setSystem(false);
        r.setPermissions(resolve(req.permissions()));
        roles.save(r);
        audit.record("role.created", "role", r.getId(), null, Map.of("code", r.getCode(),
                "permissions", req.permissions().stream().sorted().toList()));
        return RoleDto.of(r, 0);
    }

    @Transactional
    public RoleDto update(long id, RoleRequest req) {
        Role r = require(id);
        if ("ADMIN".equals(r.getCode())) {
            throw ApiException.conflict("ADMIN_ROLE_FIXED", "The Admin role always has every permission.");
        }
        if (req.code() != null && !req.code().equals(r.getCode())) {
            throw ApiException.badRequest("ROLE_CODE_FIXED", "A role code can't be changed.");
        }
        List<String> before = r.getPermissions().stream().map(Permission::getCode).sorted().toList();
        r.setName(req.name().trim());
        r.setPermissions(resolve(req.permissions()));
        audit.record("role.updated", "role", r.getId(), null,
                Map.of("before", before, "after", req.permissions().stream().sorted().toList()));
        return RoleDto.of(r, userCount(r.getId()));
    }

    @Transactional
    public void delete(long id) {
        Role r = require(id);
        if (r.isSystem()) {
            throw ApiException.conflict("SYSTEM_ROLE", "Built-in roles can't be deleted.");
        }
        if (users.anyUserHasRole(r.getId())) {
            throw ApiException.conflict("ROLE_IN_USE", "Remove this role from its users first.");
        }
        roles.delete(r);
        audit.record("role.deleted", "role", id, null, Map.of("code", r.getCode()));
    }

    private long userCount(long roleId) {
        for (Object[] row : roles.countUsersPerRole()) {
            if (((Number) row[0]).longValue() == roleId) {
                return ((Number) row[1]).longValue();
            }
        }
        return 0;
    }

    private Role require(long id) {
        return roles.findById(id).orElseThrow(() -> ApiException.notFound("ROLE_NOT_FOUND", "Role not found."));
    }

    /** A non-admin can only hand out permissions they hold themselves. */
    private Set<Permission> resolve(Set<String> codes) {
        CurrentUser me = CurrentUserHolder.require();
        if (!me.isAdmin() && codes.stream().anyMatch(c -> !me.hasPermission(c))) {
            throw ApiException.forbidden("CANNOT_GRANT", "You can only give permissions you have yourself.");
        }
        List<Permission> found = permissions.findAllById(codes);
        if (found.size() != codes.size()) {
            throw ApiException.badRequest("PERMISSION_NOT_FOUND", "One of the permissions doesn't exist.");
        }
        return new HashSet<>(found);
    }
}
