package com.pos.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Goods received from a supplier. Quantities positive; unit cost is what the supplier charges per piece.")
public record PurchaseRequest(
        @NotNull Long supplierId,
        @Size(max = 60) String supplierInvoiceNo,
        @NotNull LocalDate date,
        @Size(max = 500) String notes,
        @NotNull @Size(min = 1, max = 500) List<@Valid LineRequest> lines) {}
