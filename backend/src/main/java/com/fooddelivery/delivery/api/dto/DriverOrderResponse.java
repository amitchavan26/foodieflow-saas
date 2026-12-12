package com.fooddelivery.delivery.api.dto;

import java.time.Instant;
import java.util.UUID;

public record DriverOrderResponse(
        UUID orderId,
        String deliveryStatus,
        String orderStatus,
        String restaurantName,
        String restaurantAddress,
        String customerFirstName,
        String deliveryAddress,
        long totalAmountInCents,
        Instant assignedAt,
        Instant pickedUpAt,
        Instant deliveredAt
) {
}
