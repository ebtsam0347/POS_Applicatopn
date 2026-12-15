package com.pos.catalog.importer;

import com.pos.catalog.dto.response.ImportResult;
import com.pos.catalog.entity.Product;
import com.pos.catalog.entity.Variant;
import com.pos.catalog.repository.ProductRepository;
import com.pos.catalog.repository.VariantRepository;
import com.pos.catalog.service.CategoryService;
import com.pos.catalog.service.ProductImportSupport;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.core.service.AuditService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates or updates products and variants from import rows (Excel or Shopify).
 * Re-running the same file is safe: products match on Shopify id or article code,
 * variants on Shopify id or size + colour. A dry run does everything and then
 * rolls back, so the screen can show what would happen.
 */
@Service
@RequiredArgsConstructor
public class ProductImportService {

    private final ProductRepository products;
    private final VariantRepository variants;
    private final CategoryService categories;
    private final ProductImportSupport support;
    private final TransactionTemplate tx;
    private final AuditService audit;

    public ImportResult run(List<ImportRow> rows, boolean dryRun, String source) {
        int[] c = new int[5]; // productsCreated, productsUpdated, variantsCreated, variantsUpdated, pricesChanged
        List<ImportResult.RowError> errors = new ArrayList<>();

        tx.executeWithoutResult(status -> {
            Map<String, List<ImportRow>> byProduct = new LinkedHashMap<>();
            for (ImportRow r : rows) {
                String problem = validate(r);
                if (problem != null) {
                    errors.add(new ImportResult.RowError(r.rowNumber(), problem));
                    continue;
                }
                String key = r.shopifyProductId() != null ? "S:" + r.shopifyProductId() : "A:" + r.articleCode().trim().toUpperCase();
                byProduct.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
            }
            for (List<ImportRow> group : byProduct.values()) {
                ImportRow first = group.getFirst();
                // An existing product keeps its article code (it may have been renamed after an earlier import).
                Product p = findProduct(first).orElse(null);
                if (p == null) {
                    p = new Product();
                    p.setArticleCode(first.articleCode().trim().toUpperCase());
                    c[0]++;
                } else {
                    c[1]++;
                }
                p.setName(first.name().trim());
                p.setCategoryId(categories.resolveOrCreate(first.category()));
                if (first.season() != null && !first.season().isBlank()) p.setSeason(first.season().trim());
                if (first.shopifyProductId() != null) p.setShopifyProductId(first.shopifyProductId());
                Product saved = products.save(p);
                for (ImportRow r : group) {
                    try {
                        upsertVariant(saved, r, c);
                    } catch (ApiException e) {
                        errors.add(new ImportResult.RowError(r.rowNumber(), e.getMessage()));
                    }
                }
            }
            if (dryRun) {
                status.setRollbackOnly();
            }
        });

        ImportResult result = new ImportResult(dryRun, rows.size(), c[0], c[1], c[2], c[3], c[4], errors);
        if (!dryRun) {
            audit.record("catalog.imported", "catalog", null, null, Map.of("source", source, "rows", rows.size(),
                    "productsCreated", c[0], "variantsCreated", c[2], "pricesChanged", c[4], "errors", errors.size()));
        }
        return result;
    }

    private Optional<Product> findProduct(ImportRow r) {
        if (r.shopifyProductId() != null) {
            Optional<Product> byShopify = products.findByShopifyProductId(r.shopifyProductId());
            if (byShopify.isPresent()) return byShopify;
        }
        return products.findByArticleCode(r.articleCode().trim());
    }

    private void upsertVariant(Product p, ImportRow r, int[] c) {
        String size = r.size() == null ? "" : r.size().trim();
        String colour = r.colour() == null ? "" : r.colour().trim();
        Optional<Variant> existing = r.shopifyVariantId() != null ? variants.findByShopifyVariantId(r.shopifyVariantId())
                : Optional.empty();
        if (existing.isEmpty() && p.getId() != null) {
            existing = variants.findOption(p.getId(), size, colour);
        }
        if (existing.isEmpty()) {
            String barcode = r.barcode() != null && !r.barcode().isBlank()
                    && variants.findByBarcode(r.barcode().trim()).isEmpty() ? r.barcode() : null;
            String sku = r.sku() != null && !r.sku().isBlank() && variants.findBySku(r.sku().trim()).isEmpty()
                    ? r.sku() : null;
            support.newVariant(p, size, colour, Money.of(r.price()), barcode, sku,
                    r.reorderLevel() == null ? 0 : r.reorderLevel(), r.shopifyVariantId());
            c[2]++;
            return;
        }
        Variant v = existing.get();
        boolean changed = false;
        if (Money.of(r.price()).compareTo(v.getPrice()) != 0) {
            support.changePrice(v, Money.of(r.price()), "Import");
            c[4]++;
            changed = true;
        }
        if (r.reorderLevel() != null && r.reorderLevel() != v.getReorderLevel()) {
            v.setReorderLevel(r.reorderLevel());
            changed = true;
        }
        if (r.shopifyVariantId() != null && v.getShopifyVariantId() == null) {
            v.setShopifyVariantId(r.shopifyVariantId());
            changed = true;
        }
        if (changed) c[3]++;
    }

    private static String validate(ImportRow r) {
        if (r.articleCode() == null || !r.articleCode().trim().matches("^[A-Za-z0-9-]{2,30}$")) {
            return "Article code is missing or has characters other than letters, digits and dashes.";
        }
        if (r.name() == null || r.name().isBlank()) return "Name is missing.";
        if (r.name().trim().length() > 150) return "Name is longer than 150 characters.";
        if (r.price() == null || r.price().signum() < 0) return "Price is missing or negative.";
        if (r.size() != null && r.size().trim().length() > 20) return "Size is longer than 20 characters.";
        if (r.colour() != null && r.colour().trim().length() > 40) return "Colour is longer than 40 characters.";
        if (r.reorderLevel() != null && r.reorderLevel() < 0) return "Reorder level can't be negative.";
        return null;
    }
}
