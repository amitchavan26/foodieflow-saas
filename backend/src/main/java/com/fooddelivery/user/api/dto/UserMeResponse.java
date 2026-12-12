package com.fooddelivery.user.api.dto;

import java.util.UUID;

public record UserMeResponse(
        UUID id,
        String email,
        String fullName,
        String role,
        String status
) {
}
