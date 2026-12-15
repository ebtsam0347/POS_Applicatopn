package com.pos.common.security;

import java.util.Set;

/**
 * Who is calling, read from the access token on every request.
 *
 * <p>Permission rules: ADMIN holds everything; {@code x.write} implies
 * {@code x.read}; {@code <module>.admin} implies every permission in that module.
 */
public record CurrentUser(
        long id,
        String username,
        String fullName,
        long sessionId,
        long branchId,
        Set<String> roles,
        Set<String> permissions,
        boolean passwordChangeRequired) {

    public static final String ADMIN_ROLE = "ADMIN";

    public boolean isAdmin() {
        return roles.contains(ADMIN_ROLE);
    }

    public boolean hasPermission(String code) {
        if (isAdmin() || permissions.contains(code)) {
            return true;
        }
        if (code.endsWith(".read")
                && permissions.contains(code.substring(0, code.length() - ".read".length()) + ".write")) {
            return true;
        }
        int dot = code.indexOf('.');
        return dot > 0 && permissions.contains(code.substring(0, dot) + ".admin");
    }
}
