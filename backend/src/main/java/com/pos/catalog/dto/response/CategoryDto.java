package com.pos.catalog.dto.response;

import com.pos.catalog.entity.Category;

public record CategoryDto(long id, String name, boolean active) {

    public static CategoryDto of(Category c) {
        return new CategoryDto(c.getId(), c.getName(), c.isActive());
    }
}
