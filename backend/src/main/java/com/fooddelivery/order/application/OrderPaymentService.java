package com.fooddelivery.order.application;

import java.util.UUID;

public interface OrderPaymentService {
    void markPaid(UUID orderId, String pspOrderId);
}
