package com.pos.catalog.controller;

import com.pos.catalog.dto.request.CategoryRequest;
import com.pos.catalog.dto.response.CategoryDto;
import com.pos.catalog.service.CategoryService;
import com.pos.common.security.RequirePermission;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Categories")
@RestController
@RequestMapping("/catalog/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService service;

    @Operation(summary = "All categories")
    @GetMapping
    @RequirePermission("catalog.products.read")
    public List<CategoryDto> list() {
        return service.list();
    }

    @Operation(summary = "Add a category")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("catalog.products.write")
    public CategoryDto create(@Valid @RequestBody CategoryRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Rename or switch off a category")
    @PutMapping("/{id}")
    @RequirePermission("catalog.products.write")
    public CategoryDto update(@PathVariable long id, @Valid @RequestBody CategoryRequest req) {
        return service.update(id, req);
    }
}
