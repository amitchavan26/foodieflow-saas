package com.fooddelivery.delivery.api.dto;

import jakarta.validation.constraints.NotNull;

public record AvailabilityRequest(
        @NotNull(message = "Online flag is required")
        Boolean online
) {
}
