package com.pos.party.controller;

import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import com.pos.party.dto.request.CustomerRequest;
import com.pos.party.dto.response.CustomerDto;
import com.pos.party.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

@Tag(name = "Customers")
@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService service;

    @Operation(summary = "Search customers by name or phone")
    @GetMapping
    @RequirePermission("party.customers.read")
    public PageResponse<CustomerDto> search(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.search(q, activeOnly, page, size);
    }

    @Operation(summary = "Find a customer by phone number (the till uses this)")
    @GetMapping("/by-phone")
    @RequirePermission("party.customers.read")
    public CustomerDto byPhone(@RequestParam String phone) {
        return service.byPhone(phone);
    }

    @Operation(summary = "Add a customer")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("party.customers.write")
    public CustomerDto create(@Valid @RequestBody CustomerRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Edit a customer")
    @PutMapping("/{id}")
    @RequirePermission("party.customers.write")
    public CustomerDto update(@PathVariable long id, @Valid @RequestBody CustomerRequest req) {
        return service.update(id, req);
    }
}
