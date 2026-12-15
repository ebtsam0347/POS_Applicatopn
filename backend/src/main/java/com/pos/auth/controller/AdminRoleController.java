package com.pos.auth.controller;

import com.pos.auth.dto.request.RoleRequest;
import com.pos.auth.dto.response.PermissionDto;
import com.pos.auth.dto.response.RoleDto;
import com.pos.auth.service.RoleAdminService;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Roles")
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminRoleController {

    private final RoleAdminService service;

    @Operation(summary = "Roles with their permissions and user counts")
    @GetMapping("/roles")
    @RequirePermission("auth.roles.read")
    public List<RoleDto> roles() {
        return service.list();
    }

    @Operation(summary = "Every permission, grouped by module")
    @GetMapping("/permissions")
    @RequirePermission("auth.roles.read")
    public List<PermissionDto> permissions() {
        return service.catalog();
    }

    @Operation(summary = "Create a role")
    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("auth.roles.write")
    public RoleDto create(@Valid @RequestBody RoleRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Rename a role or change its permissions")
    @PutMapping("/roles/{id}")
    @RequirePermission("auth.roles.write")
    public RoleDto update(@PathVariable long id, @Valid @RequestBody RoleRequest req) {
        return service.update(id, req);
    }

    @Operation(summary = "Delete an unused custom role")
    @DeleteMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePermission("auth.roles.write")
    public void delete(@PathVariable long id) {
        service.delete(id);
    }
}
