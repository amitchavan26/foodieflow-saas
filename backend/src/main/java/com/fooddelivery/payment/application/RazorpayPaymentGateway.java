package com.fooddelivery.payment.application;

import java.util.UUID;

import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class RazorpayPaymentGateway implements PaymentGateway {

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;

    public RazorpayPaymentGateway(
            @Value("${razorpay.key-id:}") String keyId,
            @Value("${razorpay.key-secret:}") String keySecret,
            @Value("${razorpay.webhook-secret:}") String webhookSecret
    ) {
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = (webhookSecret == null || webhookSecret.isBlank()) ? keySecret : webhookSecret;
    }

    @Override
    public PspOrder createOrder(UUID internalOrderId, long amountInCents) {
        requireConfigured();
        try {
            RazorpayClient client = new RazorpayClient(keyId, keySecret);
            JSONObject request = new JSONObject();
            request.put("amount", amountInCents);
            request.put("currency", "INR");
            request.put("receipt", "ff_" + internalOrderId.toString().replace("-", "").substring(0, 16));
            request.put("notes", new JSONObject().put("order_id", internalOrderId.toString()));

            com.razorpay.Order created = client.orders.create(request);
            return new PspOrder(created.get("id"), amountInCents, "INR", keyId);
        } catch (RazorpayException e) {
            log.error("Razorpay order create failed for {}", internalOrderId, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment initialization failed");
        }
    }

    @Override
    public boolean verifyWebhookSignature(String payload, String signature) {
        if (webhookSecret == null || webhookSecret.isBlank() || signature == null || signature.isBlank()) {
            log.warn("Rejecting webhook: missing webhook secret or signature");
            return false;
        }
        try {
            return Utils.verifyWebhookSignature(payload, signature, webhookSecret);
        } catch (Exception e) {
            log.warn("Invalid Razorpay webhook signature: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public PspRefund refund(String pspPaymentId, long amountInCents) {
        if (pspPaymentId == null || pspPaymentId.isBlank()) {
            throw new PaymentGatewayException("Missing PSP payment id");
        }
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new PaymentGatewayException("Razorpay is not configured");
        }
        try {
            RazorpayClient client = new RazorpayClient(keyId, keySecret);
            JSONObject request = new JSONObject();
            request.put("amount", amountInCents);
            com.razorpay.Refund created = client.payments.refund(pspPaymentId, request);
            return new PspRefund(created.get("id"));
        } catch (RazorpayException e) {
            log.warn("Razorpay refund failed for payment {}: {}", pspPaymentId, e.getMessage());
            throw new PaymentGatewayException("Razorpay refund failed: " + e.getMessage(), e);
        }
    }

    private void requireConfigured() {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Razorpay is not configured. Set RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET."
            );
        }
    }
}
