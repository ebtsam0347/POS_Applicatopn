package com.pos.catalog.controller;

import com.pos.catalog.dto.response.ImportResult;
import com.pos.catalog.importer.ExcelProductImporter;
import com.pos.catalog.importer.ProductImportService;
import com.pos.catalog.shopify.ShopifyClient;
import com.pos.catalog.shopify.ShopifyMapper;
import com.pos.catalog.shopify.ShopifyProperties;
import com.pos.common.error.ApiException;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Product import")
@RestController
@RequestMapping("/catalog/import")
@RequiredArgsConstructor
public class CatalogImportController {

    private final ExcelProductImporter excel;
    private final ProductImportService importer;
    private final ShopifyClient shopify;
    private final ShopifyProperties shopifyProps;

    @Operation(summary = "Download the Excel template")
    @GetMapping("/template")
    @RequirePermission("catalog.import.run")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("products-template.xlsx").build().toString())
                .body(excel.template());
    }

    @Operation(summary = "Import products from the Excel template; dryRun=true only checks and counts")
    @PostMapping(value = "/excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("catalog.import.run")
    public ImportResult importExcel(@RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun) {
        if (file.isEmpty()) {
            throw ApiException.badRequest("FILE_EMPTY", "Choose a file.");
        }
        try {
            return importer.run(excel.read(file.getInputStream()), dryRun, "excel");
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "This file couldn't be read.");
        }
    }

    @Operation(summary = "Is Shopify connected?")
    @GetMapping("/shopify")
    @RequirePermission("catalog.import.run")
    public Map<String, Object> shopifyStatus() {
        return Map.of("configured", shopifyProps.configured(),
                "shopDomain", shopifyProps.shopDomain() == null ? "" : shopifyProps.shopDomain());
    }

    @Operation(summary = "Copy products from Shopify; dryRun=true only checks and counts")
    @PostMapping("/shopify")
    @RequirePermission("catalog.import.run")
    public ImportResult importShopify(@RequestParam(defaultValue = "true") boolean dryRun) {
        return importer.run(ShopifyMapper.toRows(shopify.fetchAllProducts()), dryRun, "shopify");
    }
}
