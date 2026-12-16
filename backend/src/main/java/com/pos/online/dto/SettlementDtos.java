package com.pos.online.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class SettlementDtos {

    private SettlementDtos() {}

    /** Delivered orders not yet paid for by the courier (COD) or gateway (PREPAID). */
    public record Outstanding(long orderId, String orderName, String customerName, String city, BigDecimal total,
            LocalDateTime fulfilledAt, int days) {}

    public record OutstandingList(String kind, List<Outstanding> orders, BigDecimal total, int count, BigDecimal olderThan7Days) {}

    /** payer: courier or gateway name, e.g. "TCS" or "PayFast". accountId: where the money came in. */
    public record SettleRequest(
            @NotNull @Pattern(regexp = "COD|GATEWAY") String kind,
            @NotBlank @Size(max = 80) String payer,
            @NotNull LocalDate date,
            @NotNull Long accountId,
            @NotEmpty @Size(max = 2000) List<Long> orderIds,
            @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal charges,
            @Size(max = 80) String reference) {}

    public record Settlement(long id, String settlementNo, String kind, String payer, LocalDate settledOn, String accountName,
            BigDecimal ordersTotal, BigDecimal charges, BigDecimal received, String reference, int orders, String entryNo,
            String createdBy, LocalDateTime createdAt) {}
}
