package com.pos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.pos.catalog.importer.ImportRow;
import com.pos.catalog.shopify.ShopifyMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ShopifyMapperTest {

    private static Map<String, Object> variant(String id, String price, List<Map<String, Object>> options) {
        return Map.of("id", id, "sku", "", "barcode", "", "price", price, "selectedOptions", options);
    }

    @Test
    void mapsSizeAndColourOptions() {
        Map<String, Object> product = Map.of(
                "id", "gid://shopify/Product/8812",
                "title", "Premium Full-Zip Bomber Jacket",
                "productType", "Outerwear",
                "variants", Map.of("nodes", List.of(
                        variant("gid://shopify/ProductVariant/1", "7000.00",
                                List.of(Map.of("name", "Color", "value", "Black"), Map.of("name", "Size", "value", "L"))),
                        variant("gid://shopify/ProductVariant/2", "7000.00",
                                List.of(Map.of("name", "Color", "value", "Black"), Map.of("name", "Size", "value", "XL"))))));

        List<ImportRow> rows = ShopifyMapper.toRows(List.of(product));

        assertThat(rows).hasSize(2);
        ImportRow first = rows.getFirst();
        assertThat(first.articleCode()).isEqualTo("SH-8812");
        assertThat(first.category()).isEqualTo("Outerwear");
        assertThat(first.colour()).isEqualTo("Black");
        assertThat(first.size()).isEqualTo("L");
        assertThat(first.price()).isEqualByComparingTo(new BigDecimal("7000"));
        assertThat(first.barcode()).isNull();
        assertThat(first.shopifyVariantId()).isEqualTo("gid://shopify/ProductVariant/1");
    }

    @Test
    void productWithoutOptionsHasEmptySizeAndColour() {
        Map<String, Object> product = Map.of("id", "gid://shopify/Product/9", "title", "Gift Box", "productType", "",
                "variants", Map.of("nodes", List.of(variant("gid://shopify/ProductVariant/9", "500",
                        List.of(Map.of("name", "Title", "value", "Default Title"))))));
        ImportRow row = ShopifyMapper.toRows(List.of(product)).getFirst();
        assertThat(row.size()).isEmpty();
        assertThat(row.colour()).isEmpty();
        assertThat(row.category()).isNull();
    }
}
