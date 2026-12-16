package com.pos.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class TransferDtos {

    private TransferDtos() {}

    public record SendRequest(@NotNull Long toBranchId, @NotEmpty @Size(max = 300) List<@Valid SendLine> lines,
            @Size(max = 300) String note) {}

    public record SendLine(@NotNull Long variantId, @NotNull @Min(1) Integer qty) {}

    /** lines: what actually arrived; leave out to receive everything that was sent. */
    public record ReceiveRequest(@Size(max = 300) List<@Valid ReceiveLine> lines, @Size(max = 300) String note) {}

    public record ReceiveLine(@NotNull Long lineId, @NotNull @Min(0) Integer qtyReceived) {}

    public record Line(long id, int lineNo, long variantId, String sku, String label, int qtySent, Integer qtyReceived,
            BigDecimal unitCost) {}

    public record Transfer(long id, String transferNo, long fromBranchId, String fromBranch, long toBranchId, String toBranch,
            String status, String note, int pieces, BigDecimal valueSent, BigDecimal valueReceived, LocalDateTime sentAt,
            String sentBy, LocalDateTime receivedAt, String receivedBy, String receiveNote, LocalDateTime cancelledAt,
            String cancelledBy, List<Line> lines) {}
}
