package com.fooddelivery.order.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectOrderRequest(
        @NotBlank(message = "Rejection reason is required")
        @Size(max = 300, message = "Rejection reason must be 300 characters or fewer")
        String reason
) {
}
