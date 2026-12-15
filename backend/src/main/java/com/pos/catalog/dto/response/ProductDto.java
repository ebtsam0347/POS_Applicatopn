package com.pos.catalog.dto.response;

import com.pos.catalog.entity.Product;
import java.util.List;

public record ProductDto(long id, String articleCode, String name, Long categoryId, String categoryName,
        String season, String description, boolean active, boolean onShopify, List<VariantDto> variants) {

    public static ProductDto of(Product p, String categoryName, List<VariantDto> variants) {
        return new ProductDto(p.getId(), p.getArticleCode(), p.getName(), p.getCategoryId(), categoryName,
                p.getSeason(), p.getDescription(), p.isActive(), p.getShopifyProductId() != null, variants);
    }
}
