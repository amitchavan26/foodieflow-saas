package com.fooddelivery.order.application;

import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.order.domain.OrderPlacedEvent;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class OrderEventListener {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("taskExecutor")
    @Retryable(retryFor = Exception.class, maxAttempts = 3, backoff = @Backoff(delay = 2000, multiplier = 2))
    public void handleOrderPlaced(OrderPlacedEvent event) {
        log.info("Order placed after payment: orderId={}, restaurantId={}", event.orderId(), event.restaurantId());
    }
}
