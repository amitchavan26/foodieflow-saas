package com.fooddelivery.payment.application;

import java.util.UUID;

public interface RefundPort {

    /**
     * Records a PENDING refund for an order inside the caller's active transaction.
     * Idempotent by orderId: if a refund row already exists, leaves it intact.
     */
    void createPendingRefund(UUID orderId, long amountInCents, String reason);
}
