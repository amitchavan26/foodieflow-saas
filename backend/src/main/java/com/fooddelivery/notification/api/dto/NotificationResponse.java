package com.fooddelivery.notification.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.notification.domain.NotificationOutbox;

public record NotificationResponse(
        UUID id,
        String type,
        String title,
        String body,
        Instant createdAt,
        boolean read
) {
    public static NotificationResponse fromEntity(NotificationOutbox row) {
        return new NotificationResponse(
                row.getId(),
                row.getType(),
                row.getTitle(),
                row.getBody(),
                row.getCreatedAt(),
                row.getReadAt() != null
        );
    }
}
