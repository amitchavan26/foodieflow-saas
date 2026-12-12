package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.UUID;

public interface DeliveryAdminPort {

    /**
     * Marks any active delivery for the order as CANCELLED and releases a BUSY driver back
     * to ONLINE (leaving SUSPENDED drivers suspended).
     */
    void cancelActiveDeliveryAndReleaseDriver(UUID orderId, UUID driverUserId, Instant now);

    /**
     * Removes an unreleased ASSIGNED delivery for the order and releases a BUSY driver back
     * to ONLINE (leaving SUSPENDED drivers suspended). Returns false if already picked up or absent.
     */
    boolean releaseAssignedDriver(UUID orderId, UUID driverUserId, Instant now);
}
