package com.fooddelivery.order.api.dto;

import java.util.UUID;

public record CreateOrderResponse(
        UUID orderId,
        String razorpayOrderId,
        long amount,
        String currency,
        String keyId,
        String name,
        String description
) {
}
