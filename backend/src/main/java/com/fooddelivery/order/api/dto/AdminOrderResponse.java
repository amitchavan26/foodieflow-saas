package com.fooddelivery.order.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.order.domain.Order;

public record AdminOrderResponse(
        UUID id,
        UUID restaurantId,
        String restaurantName,
        UUID customerUserId,
        String customerFirstName,
        UUID deliveryPartnerId,
        String driverFirstName,
        String deliveryStatus,
        String status,
        long totalAmountInCents,
        String deliveryAddress,
        String rejectionReason,
        Instant createdAt,
        Instant paidAt,
        Instant acceptedAt,
        Instant preparingAt,
        Instant readyAt,
        Instant cancelledAt,
        List<OrderItemResponse> items
) {
    public static AdminOrderResponse fromEntity(
            Order order,
            String restaurantName,
            String customerFirstName,
            String driverFirstName,
            String deliveryStatus
    ) {
        List<OrderItemResponse> itemDtos = order.getItems() == null
                ? List.of()
                : order.getItems().stream().map(OrderItemResponse::fromEntity).toList();
        long total = order.getTotalAmountInCents() == null ? 0L : order.getTotalAmountInCents();
        return new AdminOrderResponse(
                order.getId(),
                order.getRestaurantId(),
                restaurantName,
                order.getCustomerUserId(),
                customerFirstName,
                order.getDeliveryPartnerId(),
                driverFirstName,
                deliveryStatus,
                order.getStatus().name(),
                total,
                order.getDeliveryAddress(),
                order.getRejectionReason(),
                order.getCreatedAt(),
                order.getPaidAt(),
                order.getAcceptedAt(),
                order.getPreparingAt(),
                order.getReadyAt(),
                order.getCancelledAt(),
                itemDtos
        );
    }
}
