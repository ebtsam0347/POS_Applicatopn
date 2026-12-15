package com.pos.auth.dto.response;

import com.pos.auth.entity.Permission;

public record PermissionDto(String code, String module, String description) {

    public static PermissionDto of(Permission p) {
        return new PermissionDto(p.getCode(), p.getModule(), p.getDescription());
    }
}
