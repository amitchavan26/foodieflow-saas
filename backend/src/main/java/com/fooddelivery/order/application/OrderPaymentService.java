package com.fooddelivery.order.application;

import java.util.UUID;

public interface OrderPaymentService {

    PaymentMarkResult markPaid(UUID orderId, String pspOrderId, Long paidAmountInCents, String currency);

    enum PaymentMarkResult {
        MARKED_PAID,
        ALREADY_PAID,
        AMOUNT_MISMATCH,
        CURRENCY_MISMATCH,
        ORDER_CANCELLED
    }
}
