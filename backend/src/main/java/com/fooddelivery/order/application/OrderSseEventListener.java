package com.fooddelivery.order.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.common.event.OrderAcceptedEvent;
import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderPreparingEvent;
import com.fooddelivery.common.event.OrderReadyEvent;
import com.fooddelivery.common.event.OrderRejectedEvent;
import com.fooddelivery.order.domain.OrderPlacedEvent;
import com.fooddelivery.order.domain.OrderStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class OrderSseEventListener {

    private final OrderTrackingService trackingService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.PAID,
                "Payment confirmed. Waiting for the restaurant to accept."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderAccepted(OrderAcceptedEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.ACCEPTED,
                "The restaurant accepted your order."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPreparing(OrderPreparingEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.PREPARING,
                "The restaurant is preparing your order."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderReady(OrderReadyEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.READY,
                "Your order is ready. Assigning a delivery partner."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderRejected(OrderRejectedEvent event) {
        String reasonSuffix = (event.reason() != null && !event.reason().isBlank())
                ? " Reason: " + event.reason()
                : "";
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.CANCELLED,
                "Order rejected by restaurant." + reasonSuffix
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderCancelled(OrderCancelledEvent event) {
        String msg = event.refundRequired()
                ? "Order cancelled. Your refund has been initiated."
                : "Order cancelled.";
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.CANCELLED,
                msg
        );
    }
}
