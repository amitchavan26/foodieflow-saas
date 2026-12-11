package com.fooddelivery.restaurant.api.dto;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateRestaurantRequest(
        @Size(max = 200, message = "Name must be at most 200 characters")
        String name,

        @Size(max = 2000, message = "Description must be at most 2000 characters")
        String description,

        @Size(max = 100, message = "Cuisine must be at most 100 characters")
        String cuisine,

        @Size(max = 20, message = "Phone must be at most 20 characters")
        String phone,

        @Size(max = 500, message = "Address must be at most 500 characters")
        String addressLine,

        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90.0")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90.0")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180.0")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180.0")
        BigDecimal longitude,

        @Min(value = 5, message = "Prep time must be at least 5 minutes")
        @Max(value = 180, message = "Prep time must be at most 180 minutes")
        Integer prepTimeMinutes,

        @Min(value = 500, message = "Delivery radius must be at least 500 meters")
        @Max(value = 50000, message = "Delivery radius must be at most 50000 meters")
        Integer deliveryRadiusMeters,

        @Valid
        List<OpeningHourDto> openingHours
) {
}
