package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record DriverSuspendedEvent(
        UUID driverProfileId,
        UUID driverUserId,
        String reason,
        Instant occurredAt
) {
}
