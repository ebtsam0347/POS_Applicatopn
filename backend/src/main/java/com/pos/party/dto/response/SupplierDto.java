package com.pos.party.dto.response;

import com.pos.party.entity.Supplier;

public record SupplierDto(long id, String name, String contactPerson, String phone, String email, String address,
        String ntn, int paymentTermsDays, String notes, boolean active) {

    public static SupplierDto of(Supplier s) {
        return new SupplierDto(s.getId(), s.getName(), s.getContactPerson(), s.getPhone(), s.getEmail(),
                s.getAddress(), s.getNtn(), s.getPaymentTermsDays(), s.getNotes(), s.isActive());
    }
}
