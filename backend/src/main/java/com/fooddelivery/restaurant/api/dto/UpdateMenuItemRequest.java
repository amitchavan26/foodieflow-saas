package com.fooddelivery.restaurant.api.dto;

import java.util.UUID;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateMenuItemRequest(
        @Size(max = 200, message = "Name must be at most 200 characters")
        String name,

        @Size(max = 1000, message = "Description must be at most 1000 characters")
        String description,

        @Min(value = 1, message = "priceInCents must be greater than 0")
        Long priceInCents,

        UUID categoryId,

        Boolean clearCategory,

        Boolean isAvailable
) {
}
