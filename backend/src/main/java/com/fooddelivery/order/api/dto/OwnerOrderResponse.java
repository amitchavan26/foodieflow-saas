package com.fooddelivery.order.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;

public record OwnerOrderResponse(
        UUID id,
        UUID restaurantId,
        String status,
        String customerFirstName,
        String deliveryAddress,
        long totalAmountInCents,
        String rejectionReason,
        Instant createdAt,
        Instant paidAt,
        Instant acceptedAt,
        Instant preparingAt,
        Instant readyAt,
        Instant cancelledAt,
        List<OrderItemResponse> items,
        boolean driverAssigned,
        String driverFirstName,
        String deliveryStatus
) {
    public static OwnerOrderResponse fromEntity(Order order, String customerFirstName) {
        return fromEntity(order, customerFirstName, false, null, null);
    }

    public static OwnerOrderResponse fromEntity(
            Order order,
            String customerFirstName,
            boolean driverAssigned,
            String driverFirstName,
            String deliveryStatus
    ) {
        List<OrderItemResponse> items = order.getItems() == null
                ? List.of()
                : order.getItems().stream().map(OrderItemResponse::fromEntity).toList();
        long total = order.getTotalAmountInCents() == null ? 0L : order.getTotalAmountInCents();
        String safeFirstName = (customerFirstName == null || customerFirstName.isBlank())
                ? "Customer"
                : customerFirstName;
        String resolvedDeliveryStatus = deliveryStatus;
        if (resolvedDeliveryStatus == null && order.getStatus() == OrderStatus.READY) {
            resolvedDeliveryStatus = driverAssigned ? "ASSIGNED" : "WAITING_FOR_DRIVER";
        }
        return new OwnerOrderResponse(
                order.getId(),
                order.getRestaurantId(),
                order.getStatus().name(),
                safeFirstName,
                order.getDeliveryAddress(),
                total,
                order.getRejectionReason(),
                order.getCreatedAt(),
                order.getPaidAt(),
                order.getAcceptedAt(),
                order.getPreparingAt(),
                order.getReadyAt(),
                order.getCancelledAt(),
                items,
                driverAssigned,
                driverFirstName,
                resolvedDeliveryStatus
        );
    }
}
