package com.pos.inventory.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record CountDto(long id, String countNo, long branchId, String status, String notes, Long categoryId,
        Long adjustmentId, LocalDateTime createdAt, String createdBy, LocalDateTime approvedAt, String approvedBy,
        List<Line> lines) {

    /** systemQty is today's stock; difference = counted − system. */
    public record Line(long variantId, String sku, String barcode, String label, int countedQty, int systemQty,
            int difference) {}
}
