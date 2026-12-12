package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record RefundRequestedEvent(
        UUID orderId,
        String pspPaymentId,
        Instant occurredAt
) {
}
