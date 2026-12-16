package com.pos.online.shopify;

import com.pos.catalog.shopify.ShopifyClient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Shopify Admin GraphQL calls for the online sync. Scopes needed on the custom app:
 * read_products, read_inventory, write_inventory, read_orders, read_locations.
 */
@Component
@RequiredArgsConstructor
public class GraphqlShopifyGateway implements ShopifyGateway {

    private static final String LOCATIONS = """
            { locations(first: 50) { nodes { id name isActive } } }""";

    private static final String ITEMS = """
            query Items($ids: [ID!]!) { nodes(ids: $ids) { ... on ProductVariant { id inventoryItem { id } } } }""";

    private static final String SET = """
            mutation Set($input: InventorySetQuantitiesInput!) {
              inventorySetQuantities(input: $input) { userErrors { field message } }
            }""";

    private static final String ORDERS = """
            query Orders($q: String!, $cursor: String) {
              orders(first: 25, after: $cursor, sortKey: UPDATED_AT, query: $q) {
                pageInfo { hasNextPage endCursor }
                nodes {
                  id name createdAt updatedAt cancelledAt
                  displayFinancialStatus displayFulfillmentStatus paymentGatewayNames
                  phone
                  shippingAddress { name phone city address1 address2 }
                  subtotalPriceSet { shopMoney { amount } }
                  totalDiscountsSet { shopMoney { amount } }
                  totalShippingPriceSet { shopMoney { amount } }
                  totalPriceSet { shopMoney { amount } }
                  fulfillments(first: 5) { createdAt }
                  lineItems(first: 100) {
                    nodes {
                      id sku name quantity
                      variant { id }
                      originalUnitPriceSet { shopMoney { amount } }
                      totalDiscountSet { shopMoney { amount } }
                    }
                  }
                }
              }
            }""";

    private final ShopifyClient client;

    @Override
    public boolean configured() {
        return client.configured();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Location> locations() {
        Map<String, Object> data = client.graphql(LOCATIONS, Map.of());
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) ((Map<String, Object>) data.get("locations")).get("nodes");
        return nodes.stream().map(n -> new Location((String) n.get("id"), (String) n.get("name"),
                Boolean.TRUE.equals(n.get("isActive")))).toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, String> inventoryItemIds(Collection<String> variantIds) {
        Map<String, String> out = new HashMap<>();
        List<String> ids = new ArrayList<>(variantIds);
        for (int i = 0; i < ids.size(); i += 100) {
            Map<String, Object> data = client.graphql(ITEMS, Map.of("ids", ids.subList(i, Math.min(i + 100, ids.size()))));
            for (Object o : (List<Object>) data.get("nodes")) {
                if (o instanceof Map<?, ?> n && n.get("inventoryItem") instanceof Map<?, ?> item) {
                    out.put((String) n.get("id"), (String) item.get("id"));
                }
            }
        }
        return out;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> setAvailable(String locationId, List<StockQty> quantities) {
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < quantities.size(); i += 100) {
            List<Map<String, Object>> qs = quantities.subList(i, Math.min(i + 100, quantities.size())).stream()
                    .map(q -> Map.<String, Object>of("inventoryItemId", q.inventoryItemId(), "locationId", locationId,
                            "quantity", q.quantity()))
                    .toList();
            Map<String, Object> input = Map.of("name", "available", "reason", "correction",
                    "ignoreCompareQuantity", true, "quantities", qs);
            Map<String, Object> data = client.graphql(SET, Map.of("input", input));
            Map<String, Object> result = (Map<String, Object>) data.get("inventorySetQuantities");
            for (Map<String, Object> e : (List<Map<String, Object>>) result.get("userErrors")) {
                problems.add(String.valueOf(e.get("message")));
            }
        }
        return problems;
    }

    @Override
    @SuppressWarnings("unchecked")
    public OrdersPage ordersUpdatedSince(Instant since, String cursor) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("q", "updated_at:>'" + since.toString() + "'");
        vars.put("cursor", cursor);
        Map<String, Object> orders = (Map<String, Object>) client.graphql(ORDERS, vars).get("orders");
        Map<String, Object> info = (Map<String, Object>) orders.get("pageInfo");
        List<Order> out = new ArrayList<>();
        for (Map<String, Object> n : (List<Map<String, Object>>) orders.get("nodes")) {
            out.add(order(n));
        }
        return new OrdersPage(out, Boolean.TRUE.equals(info.get("hasNextPage")) ? (String) info.get("endCursor") : null);
    }

    @SuppressWarnings("unchecked")
    static Order order(Map<String, Object> n) {
        Map<String, Object> ship = n.get("shippingAddress") instanceof Map ? (Map<String, Object>) n.get("shippingAddress") : Map.of();
        List<String> gateways = n.get("paymentGatewayNames") instanceof List ? (List<String>) n.get("paymentGatewayNames") : List.of();
        String gw = String.join(", ", gateways);
        boolean cod = gateways.isEmpty() || gw.toLowerCase().matches(".*(cash on delivery|\\bcod\\b|manual).*");
        String fulfillment = (String) n.get("displayFulfillmentStatus");
        String financial = (String) n.get("displayFinancialStatus");
        Instant fulfilledAt = null;
        if (n.get("fulfillments") instanceof List<?> fs) {
            for (Object f : fs) {
                Object at = ((Map<String, Object>) f).get("createdAt");
                if (at != null) {
                    Instant t = Instant.parse((String) at);
                    if (fulfilledAt == null || t.isAfter(fulfilledAt)) fulfilledAt = t;
                }
            }
        }
        List<Line> lines = new ArrayList<>();
        Map<String, Object> li = (Map<String, Object>) n.get("lineItems");
        for (Map<String, Object> l : (List<Map<String, Object>>) li.get("nodes")) {
            Map<String, Object> v = l.get("variant") instanceof Map ? (Map<String, Object>) l.get("variant") : null;
            lines.add(new Line((String) l.get("id"), v == null ? null : (String) v.get("id"), (String) l.get("sku"),
                    (String) l.get("name"), ((Number) l.get("quantity")).intValue(), money(l.get("originalUnitPriceSet")),
                    money(l.get("totalDiscountSet"))));
        }
        String address = join(ship.get("address1"), ship.get("address2"));
        String phone = ship.get("phone") != null ? (String) ship.get("phone") : (String) n.get("phone");
        return new Order((String) n.get("id"), (String) n.get("name"), instant(n.get("createdAt")), instant(n.get("updatedAt")),
                instant(n.get("cancelledAt")), "FULFILLED".equals(fulfillment), fulfilledAt,
                "REFUNDED".equals(financial), financial, fulfillment, cod, gw.isEmpty() ? null : gw,
                (String) ship.get("name"), phone, (String) ship.get("city"), address, money(n.get("subtotalPriceSet")),
                money(n.get("totalDiscountsSet")), money(n.get("totalShippingPriceSet")), money(n.get("totalPriceSet")), lines);
    }

    @SuppressWarnings("unchecked")
    private static BigDecimal money(Object set) {
        if (!(set instanceof Map)) return BigDecimal.ZERO;
        Object shop = ((Map<String, Object>) set).get("shopMoney");
        if (!(shop instanceof Map)) return BigDecimal.ZERO;
        Object amount = ((Map<String, Object>) shop).get("amount");
        return amount == null ? BigDecimal.ZERO : new BigDecimal(amount.toString());
    }

    private static Instant instant(Object s) {
        return s == null ? null : Instant.parse(s.toString());
    }

    private static String join(Object a, Object b) {
        String x = a == null ? "" : a.toString().trim();
        String y = b == null ? "" : b.toString().trim();
        String r = x.isEmpty() ? y : y.isEmpty() ? x : x + ", " + y;
        return r.isEmpty() ? null : r;
    }
}
