package com.fooddelivery.restaurant.api.dto;

import java.util.UUID;

import com.fooddelivery.restaurant.domain.MenuCategory;

public record MenuCategoryResponse(
        UUID id,
        String name,
        int sortOrder
) {
    public static MenuCategoryResponse fromEntity(MenuCategory category) {
        return new MenuCategoryResponse(category.getId(), category.getName(), category.getSortOrder());
    }
}
