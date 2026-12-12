package com.fooddelivery.order.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.order.domain.Order;

public record OrderResponse(
        UUID id,
        UUID restaurantId,
        String status,
        long totalAmountInCents,
        long totalInCents,
        String deliveryAddress,
        Instant createdAt,
        List<OrderItemResponse> items,
        String rejectionReason,
        Instant paidAt,
        Instant acceptedAt,
        Instant preparingAt,
        Instant readyAt,
        Instant cancelledAt
) {
    public static OrderResponse fromEntity(Order order) {
        List<OrderItemResponse> items = order.getItems() == null
                ? List.of()
                : order.getItems().stream().map(OrderItemResponse::fromEntity).toList();
        long total = order.getTotalAmountInCents() == null ? 0L : order.getTotalAmountInCents();
        return new OrderResponse(
                order.getId(),
                order.getRestaurantId(),
                order.getStatus().name(),
                total,
                total,
                order.getDeliveryAddress(),
                order.getCreatedAt(),
                items,
                order.getRejectionReason(),
                order.getPaidAt(),
                order.getAcceptedAt(),
                order.getPreparingAt(),
                order.getReadyAt(),
                order.getCancelledAt()
        );
    }
}
