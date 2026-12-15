package com.pos.catalog.shopify;

import com.pos.catalog.importer.ImportRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shopify product → import rows. Article code for a new product is "SH-" plus
 * Shopify's number (rename it in the POS later; re-imports keep the new name).
 * The option called Size goes to size, Color/Colour to colour; any other
 * option values go to size so no variant is lost.
 */
public final class ShopifyMapper {

    private ShopifyMapper() {}

    @SuppressWarnings("unchecked")
    public static List<ImportRow> toRows(List<Map<String, Object>> products) {
        List<ImportRow> rows = new ArrayList<>();
        int n = 1;
        for (Map<String, Object> p : products) {
            String productId = (String) p.get("id");
            String article = "SH-" + numericId(productId);
            String title = (String) p.get("title");
            String type = blankToNull((String) p.get("productType"));
            Map<String, Object> variantConn = (Map<String, Object>) p.get("variants");
            List<Map<String, Object>> variants = variantConn == null ? List.of()
                    : (List<Map<String, Object>>) variantConn.get("nodes");
            for (Map<String, Object> v : variants) {
                String size = "";
                String colour = "";
                List<String> other = new ArrayList<>();
                for (Map<String, Object> opt : (List<Map<String, Object>>) v.getOrDefault("selectedOptions", List.of())) {
                    String name = String.valueOf(opt.get("name")).toLowerCase(Locale.ROOT);
                    String value = String.valueOf(opt.get("value")).trim();
                    if (name.contains("size")) size = value;
                    else if (name.contains("colo")) colour = value;
                    else if (!name.equals("title") && !value.equalsIgnoreCase("Default Title")) other.add(value);
                }
                if (!other.isEmpty()) {
                    String extra = String.join(" ", other);
                    size = (size.isEmpty() ? extra : size + " " + extra);
                }
                rows.add(new ImportRow(n++, article, title, type, null, cut(size, 20), cut(colour, 40),
                        price(v.get("price")), blankToNull((String) v.get("barcode")), blankToNull((String) v.get("sku")),
                        null, productId, (String) v.get("id")));
            }
        }
        return rows;
    }

    static String numericId(String gid) {
        if (gid == null) return "0";
        int slash = gid.lastIndexOf('/');
        return slash >= 0 ? gid.substring(slash + 1) : gid;
    }

    private static BigDecimal price(Object v) {
        try {
            return v == null ? null : new BigDecimal(String.valueOf(v));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
