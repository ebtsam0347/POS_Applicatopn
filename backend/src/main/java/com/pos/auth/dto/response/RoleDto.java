package com.pos.auth.dto.response;

import com.pos.auth.entity.Permission;
import com.pos.auth.entity.Role;
import java.util.List;

/** ADMIN lists no permissions: it holds all of them by rule. */
public record RoleDto(long id, String code, String name, boolean system, boolean editable, long userCount,
        List<String> permissions) {

    public static RoleDto of(Role r, long userCount) {
        boolean admin = "ADMIN".equals(r.getCode());
        return new RoleDto(r.getId(), r.getCode(), r.getName(), r.isSystem(), !admin, userCount,
                r.getPermissions().stream().map(Permission::getCode).sorted().toList());
    }
}
