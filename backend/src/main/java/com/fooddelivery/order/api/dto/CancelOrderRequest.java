package com.fooddelivery.order.api.dto;

import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
        @Size(max = 300, message = "Cancellation reason must be 300 characters or fewer")
        String reason
) {
}
