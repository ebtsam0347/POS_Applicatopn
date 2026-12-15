package com.pos.catalog.importer;

import java.math.BigDecimal;

/**
 * One variant to create or update, from Excel or Shopify. Rows with the same
 * article code (or Shopify product id) belong to one product.
 */
public record ImportRow(
        int rowNumber,
        String articleCode,
        String name,
        String category,
        String season,
        String size,
        String colour,
        BigDecimal price,
        String barcode,
        String sku,
        Integer reorderLevel,
        String shopifyProductId,
        String shopifyVariantId) {}
