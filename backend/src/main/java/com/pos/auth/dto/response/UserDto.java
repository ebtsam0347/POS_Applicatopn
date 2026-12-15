package com.pos.auth.dto.response;

import com.pos.auth.entity.User;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public record UserDto(long id, String username, String fullName, boolean enabled, boolean locked,
        boolean mustChangePassword, LocalDateTime lastLoginAt, List<RoleRef> roles, List<Long> branchIds,
        Long defaultBranchId, LocalDateTime createdAt, String createdBy) {

    public static UserDto of(User u) {
        return new UserDto(u.getId(), u.getUsername(), u.getFullName(), u.isEnabled(),
                u.isLocked(LocalDateTime.now()), u.isMustChangePassword(), u.getLastLoginAt(),
                u.getRoles().stream().map(RoleRef::of).sorted(Comparator.comparing(RoleRef::name)).toList(),
                u.getBranchIds().stream().sorted().toList(), u.getDefaultBranchId(), u.getCreatedAt(),
                u.getCreatedBy());
    }
}
