package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record DriverApprovedEvent(
        UUID driverProfileId,
        UUID driverUserId,
        Instant occurredAt
) {
}
