package com.pos.auth.dto.response;

import com.pos.auth.entity.Role;

public record RoleRef(long id, String code, String name) {

    public static RoleRef of(Role r) {
        return new RoleRef(r.getId(), r.getCode(), r.getName());
    }
}
