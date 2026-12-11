package com.fooddelivery.order.application;

import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderWorkflowSimulator {

    private final OrderRepository orderRepository;
    
    // REMOVED @Lazy: No longer needed since the cycle is broken!
    private final OrderTrackingService orderTrackingService;

    @Async
    public void simulate(UUID orderId) {
        log.info("🚀 Starting ASYNC restaurant workflow simulation for order: {}", orderId);
        try {
            Thread.sleep(3000);
            updateAndEmit(orderId, OrderStatus.PREPARING, "The restaurant is preparing your order. 👨‍🍳");

            Thread.sleep(5000);
            updateAndEmit(orderId, OrderStatus.READY, "Your order is ready! Assigning a delivery partner. 📦");

            Thread.sleep(4000);
            updateAndEmit(orderId, OrderStatus.OUT_FOR_DELIVERY, "Your order is on the way! 🛵");

            Thread.sleep(5000);
            updateAndEmit(orderId, OrderStatus.DELIVERED, "Delivered. Enjoy your meal! 🍕");

            log.info("✅ Async workflow simulation completed for order: {}", orderId);
        } catch (InterruptedException e) {
            log.error("Workflow simulation interrupted for order {}", orderId, e);
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("Unexpected error in workflow simulation for order {}", orderId, e);
        }
    }

    private void updateAndEmit(UUID orderId, OrderStatus status, String message) {
        orderRepository.findById(orderId).ifPresent(order -> {
            order.setStatus(status);
            orderRepository.save(order);
        });
        orderTrackingService.emitStatus(orderId, status, message);
    }
}