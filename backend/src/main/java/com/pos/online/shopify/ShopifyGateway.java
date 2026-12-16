package com.pos.online.shopify;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * What the online sync needs from Shopify. The real one talks to the Admin GraphQL
 * API; tests replace it. All calls go out from the shop's server, so it needs no
 * public address.
 */
public interface ShopifyGateway {

    boolean configured();

    List<Location> locations();

    /** Shopify variant gid → inventory item gid, for the variants given. */
    Map<String, String> inventoryItemIds(Collection<String> variantIds);

    /** Sets "available" at one location; returns Shopify's complaints (empty when all went in). */
    List<String> setAvailable(String locationId, List<StockQty> quantities);

    /** Orders changed after the given moment, oldest change first, one page at a time. */
    OrdersPage ordersUpdatedSince(Instant since, String cursor);

    record Location(String id, String name, boolean active) {}

    record StockQty(String inventoryItemId, int quantity) {}

    record OrdersPage(List<Order> orders, String nextCursor) {}

    /**
     * One order as the sync needs it. fulfilled: every item shipped. refunded: the
     * whole order paid back. cod: paid on delivery.
     */
    record Order(String id, String name, Instant createdAt, Instant updatedAt, Instant cancelledAt, boolean fulfilled,
            Instant fulfilledAt, boolean refunded, String financialStatus, String fulfillmentStatus, boolean cod,
            String gateway, String customerName, String phone, String city, String address, BigDecimal subtotal,
            BigDecimal discount, BigDecimal shipping, BigDecimal total, List<Line> lines) {}

    /** variantId: Shopify variant gid, null for a custom item. discount: for the whole line. */
    record Line(String id, String variantId, String sku, String title, int qty, BigDecimal unitPrice, BigDecimal discount) {}
}
