package com.pos.catalog.service;

import com.pos.catalog.entity.Product;
import com.pos.catalog.entity.Variant;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Lets the importers use ProductService's variant rules (SKU, barcode, price history). */
@Component
@RequiredArgsConstructor
public class ProductImportSupport {

    private final ProductService products;

    public Variant newVariant(Product p, String size, String colour, BigDecimal price, String barcode, String sku,
            int reorderLevel, String shopifyVariantId) {
        return products.newVariant(p, size, colour, price, barcode, sku, reorderLevel, shopifyVariantId);
    }

    public void changePrice(Variant v, BigDecimal price, String reason) {
        products.changePrice(v, price, reason);
    }
}
