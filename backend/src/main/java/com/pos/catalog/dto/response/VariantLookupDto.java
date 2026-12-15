package com.pos.catalog.dto.response;

import java.math.BigDecimal;

/** What the till and the label printer need about one variant. */
public record VariantLookupDto(long variantId, long productId, String articleCode, String productName,
        String size, String colour, String sku, String barcode, BigDecimal price, boolean active) {

    public String label() {
        String options = String.join(" / ", java.util.stream.Stream.of(colour, size)
                .filter(s -> s != null && !s.isBlank()).toList());
        return options.isEmpty() ? productName : productName + " — " + options;
    }
}
