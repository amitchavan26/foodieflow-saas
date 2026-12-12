package com.fooddelivery.order.application;

import java.util.UUID;

public interface OrderPaymentService {

    default PaymentMarkResult markPaid(UUID orderId, String pspOrderId, Long paidAmountInCents, String currency) {
        return markPaid(orderId, pspOrderId, null, paidAmountInCents, currency);
    }

    PaymentMarkResult markPaid(
            UUID orderId,
            String pspOrderId,
            String pspPaymentId,
            Long paidAmountInCents,
            String currency
    );

    enum PaymentMarkResult {
        MARKED_PAID,
        ALREADY_PAID,
        AMOUNT_MISMATCH,
        CURRENCY_MISMATCH,
        ORDER_CANCELLED
    }
}
