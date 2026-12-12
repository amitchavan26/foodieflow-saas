package com.fooddelivery.user.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.user.domain.User;

public record AdminUserResponse(
        UUID id,
        String email,
        String fullName,
        String role,
        String status,
        Instant createdAt
) {
    public static AdminUserResponse fromEntity(User u) {
        return new AdminUserResponse(
                u.getId(),
                u.getEmail(),
                u.getFullName(),
                u.getRole().name(),
                u.getStatus().name(),
                u.getCreatedAt()
        );
    }
}
