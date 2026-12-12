package com.fooddelivery.order.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface OrderDeliveryPort {

    Optional<DispatchableOrder> findOrderForDispatch(UUID orderId);

    List<DispatchableOrder> findUnassignedReadyOrders(int limit);

    Map<UUID, DispatchableOrder> findOrdersByIds(Collection<UUID> orderIds);

    boolean assignDriverIfReady(UUID orderId, UUID driverUserId, Instant now);

    boolean markOutForDeliveryIfReady(UUID orderId, UUID driverUserId, Instant now);

    boolean markDeliveredIfOutForDelivery(UUID orderId, UUID driverUserId, Instant now);

    Optional<CustomerOrderSummary> findCustomerOrderSummary(UUID orderId, UUID customerUserId);

    record DispatchableOrder(
            UUID orderId,
            UUID restaurantId,
            UUID customerUserId,
            String deliveryAddress,
            long totalAmountInCents,
            UUID deliveryPartnerId,
            String status,
            Instant readyAt,
            Instant createdAt
    ) {
    }

    record CustomerOrderSummary(
            UUID orderId,
            UUID deliveryPartnerId,
            String status
    ) {
    }
}
