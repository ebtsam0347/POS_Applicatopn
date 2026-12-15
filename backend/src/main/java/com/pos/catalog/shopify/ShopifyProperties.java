package com.pos.catalog.shopify;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pos.shopify")
public record ShopifyProperties(String shopDomain, String accessToken, String apiVersion) {

    public boolean configured() {
        return shopDomain != null && !shopDomain.isBlank() && accessToken != null && !accessToken.isBlank();
    }
}
