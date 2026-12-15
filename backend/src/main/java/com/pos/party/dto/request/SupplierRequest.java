package com.pos.party.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupplierRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 120) String contactPerson,
        @Size(max = 20) String phone,
        @Email @Size(max = 120) String email,
        @Size(max = 255) String address,
        @Size(max = 20) String ntn,
        @Min(0) Integer paymentTermsDays,
        @Size(max = 500) String notes,
        Boolean active) {}
