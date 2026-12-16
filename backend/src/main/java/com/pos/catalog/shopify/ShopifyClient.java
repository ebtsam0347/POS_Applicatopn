package com.pos.catalog.shopify;

import com.pos.common.error.ApiException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Reads products from the Shopify Admin GraphQL API (read_products scope). */
@Slf4j
@Component
public class ShopifyClient {

    // 10 products × 50 variants keeps each request well under Shopify's query cost limit.
    private static final String QUERY = """
            query Products($cursor: String) {
              products(first: 10, after: $cursor) {
                pageInfo { hasNextPage endCursor }
                nodes {
                  id title productType
                  variants(first: 50) { nodes { id sku barcode price selectedOptions { name value } } }
                }
              }
            }""";

    private final ShopifyProperties props;
    private final RestClient http;

    public ShopifyClient(ShopifyProperties props) {
        this.props = props;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(10));
        rf.setReadTimeout(Duration.ofSeconds(60));
        this.http = RestClient.builder().requestFactory(rf).build();
    }

    public boolean configured() {
        return props.configured();
    }

    /** Runs one GraphQL query or mutation and returns its "data" (throttling is retried). */
    @SuppressWarnings("unchecked")
    public Map<String, Object> graphql(String query, Map<String, Object> variables) {
        Map<String, Object> body = call(url(), query, variables == null ? Map.of() : variables);
        Object data = body.get("data");
        if (!(data instanceof Map)) {
            throw ApiException.unprocessable("SHOPIFY_EMPTY", "Shopify sent no data.");
        }
        return (Map<String, Object>) data;
    }

    private String url() {
        if (!props.configured()) {
            throw ApiException.unprocessable("SHOPIFY_NOT_CONFIGURED",
                    "Shopify isn't connected. Set POS_SHOPIFY_SHOP_DOMAIN and POS_SHOPIFY_ACCESS_TOKEN.");
        }
        return "https://" + props.shopDomain().trim() + "/admin/api/" + props.apiVersion() + "/graphql.json";
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchAllProducts() {
        String url = url();
        List<Map<String, Object>> all = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 1000; page++) {
            Map<String, Object> body = call(url, QUERY, cursor == null ? Map.of() : Map.of("cursor", cursor));
            Map<String, Object> products = (Map<String, Object>) ((Map<String, Object>) body.get("data")).get("products");
            all.addAll((List<Map<String, Object>>) products.get("nodes"));
            Map<String, Object> info = (Map<String, Object>) products.get("pageInfo");
            if (!Boolean.TRUE.equals(info.get("hasNextPage"))) {
                return all;
            }
            cursor = (String) info.get("endCursor");
        }
        return all;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> call(String url, String query, Map<String, Object> variables) {
        for (int attempt = 1; ; attempt++) {
            Map<String, Object> body;
            try {
                body = http.post().uri(url)
                        .header("X-Shopify-Access-Token", props.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("query", query, "variables", variables))
                        .retrieve()
                        .body(Map.class);
            } catch (RestClientException e) {
                log.warn("Shopify request failed: {}", e.toString());
                throw ApiException.unprocessable("SHOPIFY_UNREACHABLE",
                        "Couldn't reach Shopify. Check the shop address, the access token and the internet.");
            }
            if (body == null) {
                throw ApiException.unprocessable("SHOPIFY_EMPTY", "Shopify sent an empty answer.");
            }
            Object errors = body.get("errors");
            if (errors == null) {
                return body;
            }
            boolean throttled = errors.toString().contains("THROTTLED");
            if (throttled && attempt < 5) {
                sleep(2000L * attempt);
                continue;
            }
            log.warn("Shopify GraphQL errors: {}", errors);
            throw ApiException.unprocessable("SHOPIFY_ERROR", "Shopify refused the request: " + abbreviate(errors));
        }
    }

    private static String abbreviate(Object o) {
        String s = String.valueOf(o);
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
