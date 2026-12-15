package com.pos.catalog.controller;

import com.pos.catalog.dto.request.CreateProductRequest;
import com.pos.catalog.dto.request.UpdateProductRequest;
import com.pos.catalog.dto.request.UpdateVariantRequest;
import com.pos.catalog.dto.request.VariantRequest;
import com.pos.catalog.dto.response.PriceHistoryDto;
import com.pos.catalog.dto.response.ProductDto;
import com.pos.catalog.dto.response.ProductSummaryDto;
import com.pos.catalog.dto.response.VariantDto;
import com.pos.catalog.dto.response.VariantLookupDto;
import com.pos.catalog.service.ProductService;
import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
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

@Tag(name = "Products")
@RestController
@RequestMapping("/catalog")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService service;

    @Operation(summary = "Search products by name, article, SKU or barcode")
    @GetMapping("/products")
    @RequirePermission("catalog.products.read")
    public PageResponse<ProductSummaryDto> search(@RequestParam(required = false) String q,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.search(q, categoryId, activeOnly, page, size);
    }

    @Operation(summary = "One product with all its sizes and colours")
    @GetMapping("/products/{id}")
    @RequirePermission("catalog.products.read")
    public ProductDto get(@PathVariable long id) {
        return service.get(id);
    }

    @Operation(summary = "Create a product; one variant per size × colour")
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("catalog.products.write")
    public ProductDto create(@Valid @RequestBody CreateProductRequest req) {
        return service.create(req);
    }

    @Operation(summary = "Edit a product")
    @PutMapping("/products/{id}")
    @RequirePermission("catalog.products.write")
    public ProductDto update(@PathVariable long id, @Valid @RequestBody UpdateProductRequest req) {
        return service.update(id, req);
    }

    @Operation(summary = "Add a size/colour to a product")
    @PostMapping("/products/{id}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("catalog.products.write")
    public VariantDto addVariant(@PathVariable long id, @Valid @RequestBody VariantRequest req) {
        return service.addVariant(id, req);
    }

    @Operation(summary = "Edit a variant (price needs catalog.prices.write)")
    @PutMapping("/variants/{id}")
    @RequirePermission({"catalog.products.write", "catalog.prices.write"})
    public VariantDto updateVariant(@PathVariable long id, @Valid @RequestBody UpdateVariantRequest req) {
        return service.updateVariant(id, req);
    }

    @Operation(summary = "Price changes of a variant, newest first")
    @GetMapping("/variants/{id}/price-history")
    @RequirePermission("catalog.products.read")
    public List<PriceHistoryDto> priceHistory(@PathVariable long id) {
        return service.priceHistory(id);
    }

    @Operation(summary = "Find an item by scanned barcode or SKU (the till uses this)")
    @GetMapping("/variants/lookup")
    @RequirePermission("catalog.products.read")
    public VariantLookupDto lookup(@RequestParam String code) {
        return service.lookup(code);
    }

    @Operation(summary = "Quick search of sellable items by name, article, SKU or barcode")
    @GetMapping("/variants")
    @RequirePermission("catalog.products.read")
    public List<VariantLookupDto> quickSearch(@RequestParam(required = false) String q,
            @RequestParam(required = false) List<Long> ids,
            @RequestParam(defaultValue = "30") int limit) {
        return ids != null && !ids.isEmpty() ? service.byIds(ids) : service.quickSearch(q, limit);
    }
}
