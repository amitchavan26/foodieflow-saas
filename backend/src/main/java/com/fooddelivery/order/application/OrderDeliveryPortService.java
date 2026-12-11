package com.fooddelivery.order.application;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.infrastructure.OrderRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderDeliveryPortService implements OrderDeliveryPort {

    private final OrderRepository orderRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<DispatchableOrder> findOrderForDispatch(UUID orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return orderRepository.findById(orderId).map(OrderDeliveryPortService::toDispatchableOrder);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DispatchableOrder> findUnassignedReadyOrders(int limit) {
        int safeLimit = Math.max(1, limit);
        return orderRepository.findUnassignedReadyOrders(PageRequest.of(0, safeLimit)).stream()
                .map(OrderDeliveryPortService::toDispatchableOrder)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, DispatchableOrder> findOrdersByIds(Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DispatchableOrder> map = new HashMap<>();
        for (Order o : orderRepository.findAllById(orderIds)) {
            map.put(o.getId(), toDispatchableOrder(o));
        }
        return map;
    }

    @Override
    @Transactional
    public boolean assignDriverIfReady(UUID orderId, UUID driverUserId, Instant now) {
        return orderRepository.assignDriverIfReady(orderId, driverUserId, now) == 1;
    }

    @Override
    @Transactional
    public boolean markOutForDeliveryIfReady(UUID orderId, UUID driverUserId, Instant now) {
        return orderRepository.markOutForDeliveryIfReady(orderId, driverUserId, now) == 1;
    }

    @Override
    @Transactional
    public boolean markDeliveredIfOutForDelivery(UUID orderId, UUID driverUserId, Instant now) {
        return orderRepository.markDeliveredIfOutForDelivery(orderId, driverUserId, now) == 1;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerOrderSummary> findCustomerOrderSummary(UUID orderId, UUID customerUserId) {
        if (orderId == null || customerUserId == null) {
            return Optional.empty();
        }
        return orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .map(o -> new CustomerOrderSummary(o.getId(), o.getDeliveryPartnerId(), o.getStatus().name()));
    }

    private static DispatchableOrder toDispatchableOrder(Order o) {
        long total = o.getTotalAmountInCents() == null ? 0L : o.getTotalAmountInCents();
        return new DispatchableOrder(
                o.getId(),
                o.getRestaurantId(),
                o.getCustomerUserId(),
                o.getDeliveryAddress(),
                total,
                o.getDeliveryPartnerId(),
                o.getStatus().name(),
                o.getReadyAt(),
                o.getCreatedAt()
        );
    }
}
