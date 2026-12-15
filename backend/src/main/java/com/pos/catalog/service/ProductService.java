package com.pos.catalog.service;

import com.pos.catalog.dto.request.CreateProductRequest;
import com.pos.catalog.dto.request.UpdateProductRequest;
import com.pos.catalog.dto.request.UpdateVariantRequest;
import com.pos.catalog.dto.request.VariantRequest;
import com.pos.catalog.dto.response.PriceHistoryDto;
import com.pos.catalog.dto.response.ProductDto;
import com.pos.catalog.dto.response.ProductSummaryDto;
import com.pos.catalog.dto.response.VariantDto;
import com.pos.catalog.dto.response.VariantLookupDto;
import com.pos.catalog.entity.Category;
import com.pos.catalog.entity.PriceHistory;
import com.pos.catalog.entity.Product;
import com.pos.catalog.entity.Variant;
import com.pos.catalog.repository.CategoryRepository;
import com.pos.catalog.repository.PriceHistoryRepository;
import com.pos.catalog.repository.ProductRepository;
import com.pos.catalog.repository.VariantRepository;
import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.security.CurrentUserHolder;
import com.pos.common.web.PageResponse;
import com.pos.core.service.AuditService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Products and their size/colour variants. The variant carries the barcode, SKU
 * and price; every price change is kept in the price history.
 */
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository products;
    private final VariantRepository variants;
    private final CategoryRepository categories;
    private final PriceHistoryRepository priceHistory;
    private final AuditService audit;

    // ------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryDto> search(String q, Long categoryId, boolean activeOnly, int page, int size) {
        Page<Product> p = products.search(q == null ? "" : q.trim(), categoryId == null ? 0 : categoryId, activeOnly,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by("name")));
        Map<Long, List<Variant>> byProduct = variants.findByProductIdIn(p.getContent().stream().map(Product::getId).toList())
                .stream().collect(Collectors.groupingBy(Variant::getProductId));
        Map<Long, String> catNames = categoryNames();
        return PageResponse.of(p, prod -> {
            List<Variant> vs = byProduct.getOrDefault(prod.getId(), List.of());
            BigDecimal min = vs.stream().map(Variant::getPrice).min(Comparator.naturalOrder()).orElse(null);
            BigDecimal max = vs.stream().map(Variant::getPrice).max(Comparator.naturalOrder()).orElse(null);
            return new ProductSummaryDto(prod.getId(), prod.getArticleCode(), prod.getName(),
                    catNames.get(prod.getCategoryId()), prod.getSeason(), prod.isActive(), vs.size(), min, max);
        });
    }

    @Transactional(readOnly = true)
    public ProductDto get(long id) {
        return toDto(requireProduct(id));
    }

    /** Barcode or SKU scanned at the till; only active variants of active products. */
    @Transactional(readOnly = true)
    public VariantLookupDto lookup(String code) {
        String c = code == null ? "" : code.trim();
        Variant v = variants.findByBarcode(c).or(() -> variants.findBySku(c))
                .orElseThrow(() -> ApiException.notFound("ITEM_NOT_FOUND", "No item with this barcode or SKU."));
        Product p = requireProduct(v.getProductId());
        if (!v.isActive() || !p.isActive()) {
            throw ApiException.unprocessable("ITEM_INACTIVE", "This item is switched off and can't be sold.");
        }
        return lookupDto(v, p);
    }

    @Transactional(readOnly = true)
    public List<VariantLookupDto> quickSearch(String q, int limit) {
        String term = q == null ? "" : q.trim();
        if (term.length() < 2) {
            return List.of();
        }
        List<Variant> vs = variants.quickSearch(term, PageRequest.of(0, Math.min(Math.max(limit, 1), 100)));
        Map<Long, Product> ps = products.findAllById(vs.stream().map(Variant::getProductId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        return vs.stream()
                .sorted(java.util.Comparator.comparing((Variant v) -> ps.get(v.getProductId()).getName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Variant::getColour, java.util.Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(Variant::getSize, com.pos.catalog.support.Sizes.ORDER))
                .map(v -> lookupDto(v, ps.get(v.getProductId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<VariantLookupDto> byIds(List<Long> ids) {
        List<Variant> vs = variants.findAllById(ids);
        Map<Long, Product> ps = products.findAllById(vs.stream().map(Variant::getProductId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        return vs.stream().map(v -> lookupDto(v, ps.get(v.getProductId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<PriceHistoryDto> priceHistory(long variantId) {
        requireVariant(variantId);
        return priceHistory.findByVariantIdOrderByChangedAtDesc(variantId).stream().map(PriceHistoryDto::of).toList();
    }

    // ------------------------------------------------------------ writes

    @Transactional
    public ProductDto create(CreateProductRequest req) {
        String article = req.articleCode().trim().toUpperCase();
        if (products.findByArticleCode(article).isPresent()) {
            throw ApiException.conflict("ARTICLE_EXISTS", "Another product already uses this article code.");
        }
        Product p = new Product();
        p.setArticleCode(article);
        p.setName(req.name().trim());
        p.setCategoryId(checkCategory(req.categoryId()));
        p.setSeason(blankToNull(req.season()));
        p.setDescription(blankToNull(req.description()));
        products.save(p);

        List<String> sizes = options(req.sizes());
        List<String> colours = options(req.colours());
        int reorder = req.reorderLevel() == null ? 0 : req.reorderLevel();
        for (String colour : colours) {
            for (String size : sizes) {
                newVariant(p, size, colour, Money.of(req.price()), null, null, reorder, null);
            }
        }
        audit.record("product.created", "product", p.getId(), null,
                Map.of("article", article, "variants", sizes.size() * colours.size()));
        return toDto(p);
    }

    @Transactional
    public ProductDto update(long id, UpdateProductRequest req) {
        Product p = requireProduct(id);
        String article = req.articleCode().trim().toUpperCase();
        products.findByArticleCode(article).filter(o -> !o.getId().equals(id)).ifPresent(o -> {
            throw ApiException.conflict("ARTICLE_EXISTS", "Another product already uses this article code.");
        });
        p.setArticleCode(article);
        p.setName(req.name().trim());
        p.setCategoryId(checkCategory(req.categoryId()));
        p.setSeason(blankToNull(req.season()));
        p.setDescription(blankToNull(req.description()));
        if (req.active() != null) {
            p.setActive(req.active());
        }
        audit.record("product.updated", "product", p.getId(), null, Map.of("article", article, "active", p.isActive()));
        return toDto(p);
    }

    @Transactional
    public VariantDto addVariant(long productId, VariantRequest req) {
        Product p = requireProduct(productId);
        String size = clean(req.size());
        String colour = clean(req.colour());
        if (variants.findOption(productId, size, colour).isPresent()) {
            throw ApiException.conflict("VARIANT_EXISTS", "This size and colour already exist for the product.");
        }
        Variant v = newVariant(p, size, colour, Money.of(req.price()), req.barcode(), req.sku(),
                req.reorderLevel() == null ? 0 : req.reorderLevel(), null);
        audit.record("variant.created", "variant", v.getId(), null, Map.of("sku", v.getSku(), "barcode", v.getBarcode()));
        return VariantDto.of(v);
    }

    @Transactional
    public VariantDto updateVariant(long variantId, UpdateVariantRequest req) {
        Variant v = requireVariant(variantId);
        if (req.price() != null && Money.of(req.price()).compareTo(v.getPrice()) != 0) {
            if (!CurrentUserHolder.require().hasPermission("catalog.prices.write")) {
                throw ApiException.forbidden("PERMISSION_DENIED", "You can't change prices.");
            }
            changePrice(v, Money.of(req.price()), req.priceChangeReason());
        }
        boolean otherChanges = (req.barcode() != null && !req.barcode().trim().equals(v.getBarcode()))
                || req.reorderLevel() != null || req.active() != null;
        if (otherChanges && !CurrentUserHolder.require().hasPermission("catalog.products.write")) {
            throw ApiException.forbidden("PERMISSION_DENIED", "You can only change prices.");
        }
        if (req.barcode() != null && !req.barcode().trim().equals(v.getBarcode())) {
            String code = req.barcode().trim();
            checkBarcode(code, v.getId());
            audit.record("variant.barcode-changed", "variant", v.getId(), null,
                    Map.of("from", v.getBarcode(), "to", code));
            v.setBarcode(code);
        }
        if (req.reorderLevel() != null) {
            v.setReorderLevel(req.reorderLevel());
        }
        if (req.active() != null) {
            v.setActive(req.active());
        }
        return VariantDto.of(v);
    }

    // ------------------------------------------------------------ shared with importers

    /** Creates a variant; makes the SKU and barcode when not given. */
    Variant newVariant(Product p, String size, String colour, BigDecimal price, String barcode, String sku,
            int reorderLevel, String shopifyVariantId) {
        Variant v = new Variant();
        v.setProductId(p.getId());
        v.setSize(clean(size));
        v.setColour(clean(colour));
        v.setPrice(price);
        v.setReorderLevel(reorderLevel);
        v.setShopifyVariantId(shopifyVariantId);
        String code = barcode == null || barcode.isBlank() ? Barcodes.inStore(variants.nextBarcodeNumber()) : barcode.trim();
        checkBarcode(code, null);
        v.setBarcode(code);
        v.setSku(sku == null || sku.isBlank() ? uniqueSku(p.getArticleCode(), v.getColour(), v.getSize()) : checkSku(sku.trim()));
        return variants.save(v);
    }

    void changePrice(Variant v, BigDecimal newPrice, String reason) {
        PriceHistory h = new PriceHistory();
        h.setVariantId(v.getId());
        h.setOldPrice(v.getPrice());
        h.setNewPrice(newPrice);
        h.setReason(blankToNull(reason));
        h.setChangedAt(LocalDateTime.now());
        h.setChangedBy(CurrentUserHolder.actor());
        priceHistory.save(h);
        v.setPrice(newPrice);
    }

    void checkBarcode(String code, Long ownVariantId) {
        if (!Barcodes.isAcceptable(code)) {
            throw ApiException.badRequest("BARCODE_INVALID",
                    "Barcode must be a valid EAN-13 or 4–40 letters, digits or dashes.");
        }
        variants.findByBarcode(code).filter(o -> !Objects.equals(o.getId(), ownVariantId)).ifPresent(o -> {
            throw ApiException.conflict("BARCODE_TAKEN", "Another item already has barcode " + code + ".");
        });
    }

    Product requireProduct(long id) {
        return products.findById(id).orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "Product not found."));
    }

    Variant requireVariant(long id) {
        return variants.findById(id).orElseThrow(() -> ApiException.notFound("VARIANT_NOT_FOUND", "Item not found."));
    }

    static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    // ------------------------------------------------------------ helpers

    private String checkSku(String sku) {
        if (variants.findBySku(sku).isPresent()) {
            throw ApiException.conflict("SKU_TAKEN", "Another item already has SKU " + sku + ".");
        }
        return sku;
    }

    /** ARTICLE-COLOUR-SIZE, e.g. UG-BJ-01-BLK-L; a number is added if it is taken. */
    private String uniqueSku(String article, String colour, String size) {
        StringBuilder base = new StringBuilder(article.toUpperCase());
        String c = colour.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        if (!c.isEmpty()) base.append('-').append(c, 0, Math.min(3, c.length()));
        String s = size.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        if (!s.isEmpty()) base.append('-').append(s, 0, Math.min(6, s.length()));
        String candidate = base.length() > 55 ? base.substring(0, 55) : base.toString();
        String sku = candidate;
        for (int n = 2; variants.findBySku(sku).isPresent(); n++) {
            sku = candidate + "-" + n;
        }
        return sku;
    }

    private static List<String> options(List<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw != null) {
            raw.stream().map(ProductService::clean).filter(s -> !s.isEmpty()).forEach(out::add);
        }
        return out.isEmpty() ? List.of("") : new ArrayList<>(out);
    }

    private Long checkCategory(Long id) {
        if (id == null) return null;
        if (!categories.existsById(id)) {
            throw ApiException.badRequest("CATEGORY_NOT_FOUND", "Category not found.");
        }
        return id;
    }

    private Map<Long, String> categoryNames() {
        return categories.findAll().stream().collect(Collectors.toMap(Category::getId, Category::getName));
    }

    private ProductDto toDto(Product p) {
        String cat = p.getCategoryId() == null ? null
                : categories.findById(p.getCategoryId()).map(Category::getName).orElse(null);
        List<VariantDto> vs = variants.findByProductIdOrderBySizeAscColourAsc(p.getId()).stream()
                .sorted(java.util.Comparator.comparing(Variant::getColour, java.util.Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(Variant::getSize, com.pos.catalog.support.Sizes.ORDER))
                .map(VariantDto::of).toList();
        return ProductDto.of(p, cat, vs);
    }

    private static VariantLookupDto lookupDto(Variant v, Product p) {
        return new VariantLookupDto(v.getId(), p.getId(), p.getArticleCode(), p.getName(), v.getSize(), v.getColour(),
                v.getSku(), v.getBarcode(), v.getPrice(), v.isActive() && p.isActive());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
