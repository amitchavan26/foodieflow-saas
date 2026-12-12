package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderDriverReleasedEvent(
        UUID orderId,
        UUID previousDriverUserId,
        Instant occurredAt
) {
}
