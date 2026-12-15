package com.pos.catalog.dto.response;

import com.pos.catalog.entity.PriceHistory;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PriceHistoryDto(BigDecimal oldPrice, BigDecimal newPrice, String reason, LocalDateTime changedAt,
        String changedBy) {

    public static PriceHistoryDto of(PriceHistory h) {
        return new PriceHistoryDto(h.getOldPrice(), h.getNewPrice(), h.getReason(), h.getChangedAt(),
                h.getChangedBy());
    }
}
