package com.fooddelivery.delivery.api.dto;

import java.time.Instant;
import java.util.UUID;

public record CustomerDeliveryResponse(
        UUID orderId,
        String orderStatus,
        boolean assigned,
        String driverFirstName,
        String vehicleType,
        String deliveryStatus,
        Double coarseLatitude,
        Double coarseLongitude,
        Instant assignedAt,
        Instant pickedUpAt,
        Instant deliveredAt
) {
}
