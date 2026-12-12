package com.fooddelivery.order.application;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.common.event.DriverAssignedEvent;
import com.fooddelivery.common.event.OrderAcceptedEvent;
import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderDeliveredEvent;
import com.fooddelivery.common.event.OrderPickedUpEvent;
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

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderReady(OrderReadyEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.READY,
                "Your order is ready for pickup."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDriverAssigned(DriverAssignedEvent event) {
        String driverLabel = (event.driverFirstName() != null && !event.driverFirstName().isBlank())
                ? event.driverFirstName()
                : "Your driver";
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.READY,
                driverLabel + " has been assigned and is heading to the restaurant."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPickedUp(OrderPickedUpEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.OUT_FOR_DELIVERY,
                "Your order has been picked up and is on the way."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderDelivered(OrderDeliveredEvent event) {
        trackingService.emitStatus(
                event.orderId(),
                OrderStatus.DELIVERED,
                "Delivered. Enjoy your meal."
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
