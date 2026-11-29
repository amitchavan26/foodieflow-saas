package com.fooddelivery.order.api.dto;

import com.fooddelivery.order.domain.OrderItem;

public record OrderItemResponse(
        String name,
        int quantity,
        long priceInCents
) {
    public static OrderItemResponse fromEntity(OrderItem item) {
        return new OrderItemResponse(
                item.getNameSnapshot(),
                item.getQuantity(),
                item.getUnitPriceInCents()
        );
    }
}
