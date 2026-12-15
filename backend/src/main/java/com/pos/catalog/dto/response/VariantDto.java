package com.pos.catalog.dto.response;

import com.pos.catalog.entity.Variant;
import java.math.BigDecimal;

public record VariantDto(long id, String sku, String barcode, String size, String colour, BigDecimal price,
        int reorderLevel, boolean active, boolean onShopify, long version) {

    public static VariantDto of(Variant v) {
        return new VariantDto(v.getId(), v.getSku(), v.getBarcode(), v.getSize(), v.getColour(), v.getPrice(),
                v.getReorderLevel(), v.isActive(), v.getShopifyVariantId() != null, v.getVersion());
    }
}
