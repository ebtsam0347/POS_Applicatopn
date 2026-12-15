package com.pos.party.dto.response;

import com.pos.party.entity.Customer;
import java.math.BigDecimal;

public record CustomerDto(long id, String name, String phone, String email, String address, BigDecimal creditLimit,
        String notes, boolean active) {

    public static CustomerDto of(Customer c) {
        return new CustomerDto(c.getId(), c.getName(), c.getPhone(), c.getEmail(), c.getAddress(), c.getCreditLimit(),
                c.getNotes(), c.isActive());
    }
}
