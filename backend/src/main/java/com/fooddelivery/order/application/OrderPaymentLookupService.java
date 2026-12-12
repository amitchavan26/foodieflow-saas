package com.fooddelivery.order.application;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.infrastructure.OrderRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderPaymentLookupService implements OrderPaymentLookupPort {

    private final OrderRepository orderRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findPspPaymentId(UUID orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return orderRepository.findById(orderId).map(Order::getPspPaymentId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findCustomerUserId(UUID orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return orderRepository.findById(orderId).map(Order::getCustomerUserId);
    }
}
