package com.pos.online.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class OnlineDtos {

    private OnlineDtos() {}

    /** Connection and job health for the sync screen. */
    public record SyncStatus(boolean configured, String shopDomain, boolean enabled, String locationId, long branchId,
            long linkedVariants, long pushedVariants, long openOrders, long needsAttention,
            Run lastStock, Run lastOrders, List<Run> recent) {}

    public record Run(long id, String kind, LocalDateTime startedAt, LocalDateTime finishedAt, boolean ok, int changed,
            String message) {}

    public record SyncSettings(boolean enabled, String locationId, Long branchId) {}

    public record OrderSummary(long id, String orderName, String status, String paymentKind, String customerName,
            String city, BigDecimal total, int pieces, LocalDateTime placedAt, LocalDateTime fulfilledAt, String saleNo,
            String attention) {}

    public record OrderLine(long id, Long variantId, String sku, String title, int qty, BigDecimal unitPrice,
            BigDecimal discount, BigDecimal costTotal) {}

    public record OrderDetail(OrderSummary order, String gateway, String phone, String address, String financialStatus,
            String fulfillmentStatus, BigDecimal subtotal, BigDecimal discount, BigDecimal shipping, BigDecimal costTotal,
            LocalDateTime cancelledAt, LocalDateTime returnedAt, String saleEntryNo, String returnEntryNo,
            List<OrderLine> lines) {}

    public record OrdersPage(List<OrderSummary> items, long total, Counts counts) {}

    public record Counts(long open, long fulfilled, long cancelled, long returned, long attention) {}
}
