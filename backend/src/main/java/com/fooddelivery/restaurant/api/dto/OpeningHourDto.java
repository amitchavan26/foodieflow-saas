package com.fooddelivery.restaurant.api.dto;

import com.fooddelivery.restaurant.domain.RestaurantOpeningHour;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record OpeningHourDto(
        @NotNull(message = "dayOfWeek is required")
        @Min(value = 1, message = "dayOfWeek must be between 1 (Mon) and 7 (Sun)")
        @Max(value = 7, message = "dayOfWeek must be between 1 (Mon) and 7 (Sun)")
        Integer dayOfWeek,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "openTime must be HH:mm")
        String openTime,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "closeTime must be HH:mm")
        String closeTime,

        boolean closed
) {
    public static OpeningHourDto fromEntity(RestaurantOpeningHour entity) {
        return new OpeningHourDto(
                (int) entity.getDayOfWeek(),
                entity.getOpenTime(),
                entity.getCloseTime(),
                entity.isClosed()
        );
    }
}
