package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record DriverAssignedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        UUID driverUserId,
        String driverFirstName,
        String vehicleType,
        Instant occurredAt
) {
}
