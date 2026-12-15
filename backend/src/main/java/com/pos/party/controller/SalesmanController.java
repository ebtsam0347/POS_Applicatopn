package com.pos.party.controller;

import com.pos.common.security.RequirePermission;
import com.pos.party.dto.request.SalesmanRequest;
import com.pos.party.dto.response.SalesmanDto;
import com.pos.party.service.SalesmanService;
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

@Tag(name = "Salesmen")
@RestController
@RequestMapping("/salesmen")
@RequiredArgsConstructor
public class SalesmanController {

    private final SalesmanService service;

    @Operation(summary = "Salesmen, optionally of one branch")
    @GetMapping
    @RequirePermission("party.salesmen.read")
    public List<SalesmanDto> list(@RequestParam(required = false) Long branchId) {
        return service.list(branchId);
    }

    @Operation(summary = "Add a salesman")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("party.salesmen.write")
    public SalesmanDto create(@Valid @RequestBody SalesmanRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Edit a salesman or their commission")
    @PutMapping("/{id}")
    @RequirePermission("party.salesmen.write")
    public SalesmanDto update(@PathVariable long id, @Valid @RequestBody SalesmanRequest req) {
        return service.update(id, req);
    }
}
