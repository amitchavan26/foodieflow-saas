package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record UserSuspendedEvent(
        UUID userId,
        String reason,
        Instant occurredAt
) {
}
