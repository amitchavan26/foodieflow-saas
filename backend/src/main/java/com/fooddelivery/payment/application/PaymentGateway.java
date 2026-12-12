package com.fooddelivery.payment.application;

import java.util.UUID;

public interface PaymentGateway {

    PspOrder createOrder(UUID internalOrderId, long amountInCents);

    boolean verifyWebhookSignature(String payload, String signature);

    boolean verifyPaymentSignature(String pspOrderId, String pspPaymentId, String signature);

    PspRefund refund(String pspPaymentId, long amountInCents);

    record PspOrder(String pspOrderId, long amountInCents, String currency, String publicKeyId) {
    }

    record PspRefund(String pspRefundId) {
    }
}
