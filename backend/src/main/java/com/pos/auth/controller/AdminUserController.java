package com.pos.auth.controller;

import com.pos.auth.dto.request.CreateUserRequest;
import com.pos.auth.dto.request.ResetPasswordRequest;
import com.pos.auth.dto.request.SetRolesRequest;
import com.pos.auth.dto.request.UpdateUserRequest;
import com.pos.auth.dto.response.SessionDto;
import com.pos.auth.dto.response.UserDto;
import com.pos.auth.service.SessionService;
import com.pos.auth.service.UserAdminService;
import com.pos.common.error.ApiException;
import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import com.pos.core.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Users")
@RestController
@RequestMapping("/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserAdminService service;
    private final SessionService sessions;
    private final AuditService audit;

    @Operation(summary = "List users")
    @GetMapping
    @RequirePermission("auth.users.read")
    public PageResponse<UserDto> list(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.list(q, page, size);
    }

    @Operation(summary = "One user")
    @GetMapping("/{id}")
    @RequirePermission("auth.users.read")
    public UserDto get(@PathVariable long id) {
        return service.get(id);
    }

    @Operation(summary = "Create a user with a temporary password (also needs auth.roles.assign)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("auth.users.write")
    public UserDto create(@Valid @RequestBody CreateUserRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Edit name, branches, or enable/disable")
    @PutMapping("/{id}")
    @RequirePermission("auth.users.write")
    public UserDto update(@PathVariable long id, @Valid @RequestBody UpdateUserRequest req) {
        return service.update(id, req);
    }

    @Operation(summary = "Replace a user's roles (signs them out)")
    @PutMapping("/{id}/roles")
    @RequirePermission("auth.roles.assign")
    public UserDto setRoles(@PathVariable long id, @Valid @RequestBody SetRolesRequest req) {
        return service.setRoles(id, req);
    }

    @Operation(summary = "Set a temporary password (signs them out, unlocks)")
    @PostMapping("/{id}/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePermission("auth.users.write")
    public void resetPassword(@PathVariable long id, @Valid @RequestBody ResetPasswordRequest req) {
        service.resetPassword(id, req);
    }

    @Operation(summary = "Unlock after too many wrong passwords")
    @PostMapping("/{id}/unlock")
    @RequirePermission("auth.users.write")
    public UserDto unlock(@PathVariable long id) {
        return service.unlock(id);
    }

    @Operation(summary = "A user's signed-in devices")
    @GetMapping("/{id}/sessions")
    @RequirePermission("auth.sessions.manage")
    public List<SessionDto> sessions(@PathVariable long id) {
        service.require(id);
        return sessions.active(id).stream().map(s -> SessionDto.of(s, -1)).toList();
    }

    @Operation(summary = "Sign a user out of every device")
    @DeleteMapping("/{id}/sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePermission("auth.sessions.manage")
    public void revokeAll(@PathVariable long id) {
        service.require(id);
        int n = sessions.revokeAll(id, "SIGNED_OUT_BY_ADMIN");
        audit.record("user.signed-out", "user", id, null, Map.of("sessions", n));
    }

    @Operation(summary = "Sign one device out")
    @DeleteMapping("/{id}/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePermission("auth.sessions.manage")
    public void revokeOne(@PathVariable long id, @PathVariable long sessionId) {
        var s = sessions.require(sessionId);
        if (!s.getUserId().equals(id)) {
            throw ApiException.notFound("SESSION_NOT_FOUND", "Session not found.");
        }
        sessions.revoke(s, "SIGNED_OUT_BY_ADMIN");
        audit.record("user.signed-out", "user", id, null, Map.of("sessionId", sessionId));
    }
}
