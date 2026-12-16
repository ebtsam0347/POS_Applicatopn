package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

@Schema(description = """
        A bill from the till. The idempotency key is a fresh UUID per bill: sending the same key again
        (a retry after a dropped connection) returns the bill already saved instead of selling twice.""")
public record CheckoutRequest(
        @NotBlank @Size(max = 64) String idempotencyKey,
        Long customerId,
        Long salesmanId,
        @NotNull @Size(min = 1, max = 200) List<@Valid SaleLineRequest> lines,
        @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal billDiscountAmount,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal billDiscountPercent,
        @NotNull @Size(max = 10) List<@Valid PaymentRequest> payments,
        @Size(max = 200) String overrideToken,
        @Size(max = 500) String notes,
        @jakarta.validation.constraints.Min(0) Integer redeemPoints,
        @Size(max = 200) String reservedOverrideToken,
        /** Set by a till that made this sale while it couldn't reach the server: when it happened. */
        java.time.LocalDateTime offlineAt,
        /** The number printed on the offline receipt, e.g. OFF-7-0003. */
        @Size(max = 40) String offlineRef) {}
