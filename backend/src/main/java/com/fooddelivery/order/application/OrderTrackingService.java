package com.fooddelivery.order.application;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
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
    private final Map<UUID, SseEmitter> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID orderId, UUID customerUserId) {
        Order order = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        SseEmitter emitter = new SseEmitter(3_600_000L);
        SseEmitter previous = emitters.put(orderId, emitter);
        if (previous != null) {
            previous.complete();
        }

        emitter.onCompletion(() -> emitters.remove(orderId, emitter));
        emitter.onTimeout(() -> emitters.remove(orderId, emitter));
        emitter.onError(e -> emitters.remove(orderId, emitter));

        // 1. Emit initial status immediately
        emit(emitter, order.getStatus(), messageFor(order.getStatus()));
        
        // 2. Start the background simulation automatically!
        simulateRestaurantWorkflow(orderId);
        
        return emitter;
    }

    @Async
    public void simulateRestaurantWorkflow(UUID orderId) {
        log.info("🚀 Starting restaurant workflow simulation for order: {}", orderId);
        try {
            // Wait 3 seconds, then move to PREPARING
            Thread.sleep(3000);
            emitStatus(orderId, OrderStatus.PREPARING, "The restaurant is preparing your order. 👨‍🍳");

            // Wait 5 seconds, then move to READY
            Thread.sleep(5000);
            emitStatus(orderId, OrderStatus.READY, "Your order is ready! Assigning a delivery partner. 📦");

            // Wait 4 seconds, then move to OUT_FOR_DELIVERY
            Thread.sleep(4000);
            emitStatus(orderId, OrderStatus.OUT_FOR_DELIVERY, "Your order is on the way! 🛵");

            // Wait 5 seconds, then move to DELIVERED
            Thread.sleep(5000);
            emitStatus(orderId, OrderStatus.DELIVERED, "Delivered. Enjoy your meal! 🍕");

            log.info("✅ Workflow simulation completed for order: {}", orderId);
        } catch (InterruptedException e) {
            log.error("Workflow simulation interrupted for order {}", orderId, e);
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("Unexpected error in workflow simulation for order {}", orderId, e);
        }
    }

    public void emitStatus(UUID orderId, OrderStatus status, String message) {
        SseEmitter emitter = emitters.get(orderId);
        if (emitter == null) {
            log.warn("No active emitter found for order {}", orderId);
            return;
        }
        
        // Update the database so the status persists
        orderRepository.findById(orderId).ifPresent(order -> {
            order.setStatus(status);
            orderRepository.save(order);
        });

        emit(emitter, status, message);
        
        if (status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED) {
            emitter.complete();
            emitters.remove(orderId);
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

    private static String messageFor(OrderStatus status) {
        return switch (status) {
            case PENDING_PAYMENT -> "Waiting for payment confirmation.";
            case PAID, PENDING_ACCEPTANCE -> "Payment confirmed. Waiting for the restaurant to accept.";
            case ACCEPTED, PREPARING -> "The restaurant is preparing your order.";
            case READY -> "Your order is ready. Assigning a delivery partner.";
            case OUT_FOR_DELIVERY -> "Your order is on the way.";
            case DELIVERED -> "Delivered. Enjoy your meal.";
            case CANCELLED -> "This order was cancelled.";
        };
    }
}