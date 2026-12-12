package com.fooddelivery.restaurant.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank(message = "Category name is required")
        @Size(max = 100, message = "Category name must be at most 100 characters")
        String name,

        @NotNull(message = "sortOrder is required")
        @Min(value = 0, message = "sortOrder must be >= 0")
        @Max(value = 1000, message = "sortOrder must be <= 1000")
        Integer sortOrder
) {
}
