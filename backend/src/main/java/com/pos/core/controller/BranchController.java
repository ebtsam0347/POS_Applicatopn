package com.pos.core.controller;

import com.pos.common.security.CurrentUserHolder;
import com.pos.common.security.RequirePermission;
import com.pos.core.dto.request.BranchRequest;
import com.pos.core.dto.response.BranchDto;
import com.pos.core.service.BranchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Branches")
@RestController
@RequestMapping("/branches")
@RequiredArgsConstructor
public class BranchController {

    private final BranchService service;

    @Operation(summary = "List branches (any signed-in user; inactive ones only with branches.manage)")
    @GetMapping
    public List<BranchDto> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        boolean canManage = CurrentUserHolder.require().hasPermission("branches.manage");
        return service.list(includeInactive && canManage);
    }

    @Operation(summary = "Create a branch")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("branches.manage")
    public BranchDto create(@Valid @RequestBody BranchRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Edit a branch")
    @PutMapping("/{id}")
    @RequirePermission("branches.manage")
    public BranchDto update(@PathVariable long id, @Valid @RequestBody BranchRequest req) {
        return service.update(id, req);
    }
}
