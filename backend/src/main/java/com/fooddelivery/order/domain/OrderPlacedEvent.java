package com.fooddelivery.order.domain;

import java.util.UUID;

public record OrderPlacedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        long totalAmountInCents
) {
}
