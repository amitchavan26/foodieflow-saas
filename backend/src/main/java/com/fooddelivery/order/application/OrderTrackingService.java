package com.fooddelivery.order.application;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderTrackingService {

    private final OrderRepository orderRepository;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4);
    private final Map<UUID, SseEmitter> emitters = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastActivity = new ConcurrentHashMap<>();

    // Heartbeat interval - 15 seconds to keep connection alive
    private static final long HEARTBEAT_INTERVAL_MS = 15_000L;
    // Connection timeout - 1 hour
    private static final long CONNECTION_TIMEOUT_MS = 3_600_000L;

    public SseEmitter subscribe(UUID orderId, UUID customerUserId) {
        Order order = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        SseEmitter emitter = new SseEmitter(CONNECTION_TIMEOUT_MS);
        SseEmitter previous = emitters.put(orderId, emitter);
        if (previous != null) {
            previous.complete();
        }

        // Track last activity for cleanup
        lastActivity.put(orderId, System.currentTimeMillis());

        emitter.onCompletion(() -> {
            emitters.remove(orderId, emitter);
            lastActivity.remove(orderId);
            log.debug("SSE connection completed for order {}", orderId);
        });
        emitter.onTimeout(() -> {
            emitters.remove(orderId, emitter);
            lastActivity.remove(orderId);
            log.debug("SSE connection timed out for order {}", orderId);
        });
        emitter.onError(e -> {
            emitters.remove(orderId, emitter);
            lastActivity.remove(orderId);
            log.warn("SSE connection error for order {}: {}", orderId, e.getMessage());
        });

        // 1. Emit initial status immediately
        emit(emitter, order.getStatus(), messageFor(order.getStatus(), order.getRejectionReason()));
        
        // 2. Schedule heartbeat to keep connection alive
        scheduleHeartbeat(orderId, emitter);
        return emitter;
    }

    private void scheduleHeartbeat(UUID orderId, SseEmitter emitter) {
        scheduler.scheduleAtFixedRate(() -> {
            if (emitters.get(orderId) == null) {
                // Connection closed, stop heartbeat
                return;
            }
            try {
                // Send heartbeat event
            emitter.send(SseEmitter.event()
                        .name("heartbeat")
                        .data(Map.of("timestamp", Instant.now().toEpochMilli())));
                lastActivity.put(orderId, System.currentTimeMillis());
        } catch (IOException e) {
                log.debug("Heartbeat failed for order {}: {}", orderId, e.getMessage());
                emitters.remove(orderId, emitter);
                lastActivity.remove(orderId);
        }
        }, HEARTBEAT_INTERVAL_MS, HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public void emitStatus(UUID orderId, OrderStatus status, String message) {
        SseEmitter emitter = emitters.get(orderId);
        if (emitter == null) {
            log.warn("No active emitter found for order {}", orderId);
            return;
        }
        emit(emitter, status, message);
        if (status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED) {
            emitter.complete();
            emitters.remove(orderId);
            lastActivity.remove(orderId);
        }
    }

    private void emit(SseEmitter emitter, OrderStatus status, String message) {
        try {
            emitter.send(SseEmitter.event()
                    .name("status-update")
                    .data(Map.of("status", status.name(), "message", message)));
        } catch (IOException e) {
            log.warn("Failed to send SSE event: {}", e.getMessage());
        }
    }

    private static String messageFor(OrderStatus status, String rejectionReason) {
        return switch (status) {
            case PENDING_PAYMENT -> "Waiting for payment confirmation.";
            case PAID, PENDING_ACCEPTANCE -> "Payment confirmed. Waiting for the restaurant to accept.";
            case ACCEPTED -> "The restaurant accepted your order.";
            case PREPARING -> "The restaurant is preparing your order.";
            case READY -> "Your order is ready. Assigning a delivery partner.";
            case OUT_FOR_DELIVERY -> "Your order is on the way.";
            case DELIVERED -> "Delivered. Enjoy your meal.";
            case CANCELLED -> (rejectionReason != null && !rejectionReason.isBlank())
                    ? "Order cancelled: " + rejectionReason
                    : "This order was cancelled.";
        };
    }
}