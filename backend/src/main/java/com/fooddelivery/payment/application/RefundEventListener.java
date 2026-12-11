package com.fooddelivery.payment.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderRejectedEvent;
import com.fooddelivery.common.event.RefundRequestedEvent;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class RefundEventListener {

    private final RefundService refundService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleOrderRejected(OrderRejectedEvent event) {
        refundService.processRefund(event.orderId(), event.pspPaymentId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleOrderCancelled(OrderCancelledEvent event) {
        if (event.refundRequired()) {
            refundService.processRefund(event.orderId(), event.pspPaymentId());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleRefundRequested(RefundRequestedEvent event) {
        refundService.processRefund(event.orderId(), event.pspPaymentId());
    }
}
