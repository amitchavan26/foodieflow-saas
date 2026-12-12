package com.fooddelivery.delivery.application;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.common.event.OrderDriverReleasedEvent;
import com.fooddelivery.common.event.OrderReadyEvent;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DeliveryEventListener {

    private final DispatchService dispatchService;

    @Order(Ordered.LOWEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderReady(OrderReadyEvent event) {
        dispatchService.dispatchOrder(event.orderId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDriverReleased(OrderDriverReleasedEvent event) {
        dispatchService.dispatchOrder(event.orderId());
    }
}
