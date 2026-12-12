package com.fooddelivery.user.api.dto;

import jakarta.validation.constraints.Size;

public record AdminUserReasonRequest(
        @Size(max = 300, message = "Reason must be 300 characters or fewer")
        String reason
) {
}
