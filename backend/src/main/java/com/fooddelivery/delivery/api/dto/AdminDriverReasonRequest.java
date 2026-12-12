package com.fooddelivery.delivery.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminDriverReasonRequest(
        @NotBlank(message = "Reason is required")
        @Size(max = 300, message = "Reason must be 300 characters or fewer")
        String reason
) {
}
