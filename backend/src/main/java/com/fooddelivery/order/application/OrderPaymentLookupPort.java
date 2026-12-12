package com.fooddelivery.order.application;

import java.util.Optional;
import java.util.UUID;

public interface OrderPaymentLookupPort {

    Optional<String> findPspPaymentId(UUID orderId);

    Optional<UUID> findCustomerUserId(UUID orderId);
}
