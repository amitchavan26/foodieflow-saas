package com.fooddelivery.payment.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class RazorpayPaymentGatewayTest {

    @Test
    void verifyWebhookSignature_validatesHmacAndRejectsBadOrMissingSignatures() throws Exception {
        String secret = "test_webhook_secret";
        String payload = "{\"id\":\"evt_1\",\"event\":\"order.paid\"}";
        RazorpayPaymentGateway gateway = new RazorpayPaymentGateway("rzp_test_dummy", "secret_dummy", secret);

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String validSignature = HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));

        assertThat(gateway.verifyWebhookSignature(payload, validSignature)).isTrue();
        assertThat(gateway.verifyWebhookSignature(payload, null)).isFalse();
        assertThat(gateway.verifyWebhookSignature(payload, "   ")).isFalse();
        assertThat(gateway.verifyWebhookSignature(payload, "0000000000000000")).isFalse();
    }

    @Test
    void verifyPaymentSignature_validatesOrderPipePaymentHmacInConstantTime() throws Exception {
        String keySecret = "test_key_secret_123456";
        RazorpayPaymentGateway gateway = new RazorpayPaymentGateway("rzp_test_dummy", keySecret, "whsec_dummy");

        String orderId = "order_RzpOrder123";
        String paymentId = "pay_RzpPay456";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(keySecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String validSig = HexFormat.of().formatHex(
                mac.doFinal((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8)));

        assertThat(gateway.verifyPaymentSignature(orderId, paymentId, validSig)).isTrue();
        assertThat(gateway.verifyPaymentSignature(orderId, paymentId, validSig.toUpperCase())).isTrue();
        assertThat(gateway.verifyPaymentSignature("order_DIFFERENT_999", paymentId, validSig)).isFalse();
        assertThat(gateway.verifyPaymentSignature(orderId, paymentId, "0000000000000000")).isFalse();
        assertThat(gateway.verifyPaymentSignature(orderId, paymentId, null)).isFalse();
        assertThat(gateway.verifyPaymentSignature(orderId, paymentId, "  ")).isFalse();
        assertThat(gateway.verifyPaymentSignature(orderId, null, validSig)).isFalse();
        assertThat(gateway.verifyPaymentSignature(null, paymentId, validSig)).isFalse();
    }
}
