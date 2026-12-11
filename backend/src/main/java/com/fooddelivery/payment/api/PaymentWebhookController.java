package com.fooddelivery.payment.api;

import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooddelivery.order.application.OrderPaymentService;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.domain.WebhookEventLog;
import com.fooddelivery.payment.infrastructure.WebhookEventLogRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/v1/webhooks/razorpay")
@RequiredArgsConstructor
public class PaymentWebhookController {

    private final PaymentGateway paymentGateway;
    private final WebhookEventLogRepository webhookEventLogRepository;
    private final OrderPaymentService orderPaymentService;
    private final ObjectMapper objectMapper;

    @PostMapping
    @Transactional
    public ResponseEntity<String> handleRazorpayWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature
    ) {
        if (!paymentGateway.verifyWebhookSignature(payload, signature)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid webhook signature");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            String eventType = root.path("event").asText();
            if (!"payment.captured".equals(eventType) && !"order.paid".equals(eventType)) {
                return ResponseEntity.ok("ignored");
            }

            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
            JsonNode entity = "order.paid".equals(eventType)
                    ? root.path("payload").path("order").path("entity")
                    : paymentEntity;

            String eventId = firstNonBlank(root.path("id").asText(null), entity.path("id").asText(null));
            if (eventId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook missing event id");
            }
            if (webhookEventLogRepository.findByEventId(eventId).isPresent()) {
                return ResponseEntity.ok("duplicate");
            }

            WebhookEventLog logRow = new WebhookEventLog();
            logRow.setEventId(eventId);
            logRow.setProvider("RAZORPAY");
            logRow.setEventType(eventType);
            logRow.setPayload(payload);
            try {
                webhookEventLogRepository.saveAndFlush(logRow);
            } catch (DataIntegrityViolationException duplicate) {
                return ResponseEntity.ok("duplicate");
            }

            String notesOrderId = firstNonBlank(
                    entity.path("notes").path("order_id").asText(null),
                    paymentEntity.path("notes").path("order_id").asText(null)
            );
            String pspOrderId = firstNonBlank(
                    entity.path("order_id").asText(null),
                    "order.paid".equals(eventType) ? entity.path("id").asText(null) : null
            );
            String pspPaymentId = firstNonBlank(paymentEntity.path("id").asText(null));
            JsonNode amountNode = "order.paid".equals(eventType) && entity.hasNonNull("amount_paid")
                    ? entity.path("amount_paid")
                    : entity.path("amount");
            Long paidAmountInCents = amountNode.isIntegralNumber() ? amountNode.asLong() : null;
            String currency = firstNonBlank(entity.path("currency").asText(null));
            UUID orderId = parseUuid(notesOrderId);

            OrderPaymentService.PaymentMarkResult result =
                    orderPaymentService.markPaid(orderId, pspOrderId, pspPaymentId, paidAmountInCents, currency);
            return switch (result) {
                case MARKED_PAID -> ResponseEntity.ok("ok");
                case ALREADY_PAID -> ResponseEntity.ok("already_paid");
                case AMOUNT_MISMATCH -> ResponseEntity.ok("amount_mismatch");
                case CURRENCY_MISMATCH -> ResponseEntity.ok("currency_mismatch");
                case ORDER_CANCELLED -> ResponseEntity.ok("order_cancelled");
            };
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to process Razorpay webhook", e);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid webhook payload");
        }
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank() && !"null".equals(value)) {
                return value;
            }
        }
        return null;
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
