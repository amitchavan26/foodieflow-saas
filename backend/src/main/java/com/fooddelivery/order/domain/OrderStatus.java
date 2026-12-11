package com.fooddelivery.order.domain;

public enum OrderStatus {
    PENDING_PAYMENT,
    PAID,
    /** Legacy/unused state kept for enum compatibility; restaurant confirmation transitions directly from PAID. */
    PENDING_ACCEPTANCE,
    ACCEPTED,
    PREPARING,
    READY,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED;

    public boolean canTransitionTo(OrderStatus next) {
        if (next == null) {
            return false;
        }
        return switch (this) {
            case PENDING_PAYMENT -> next == PAID || next == CANCELLED;
            case PAID -> next == ACCEPTED || next == CANCELLED;
            case ACCEPTED -> next == PREPARING;
            case PREPARING -> next == READY;
            case READY -> next == OUT_FOR_DELIVERY;
            case OUT_FOR_DELIVERY -> next == DELIVERED;
            case PENDING_ACCEPTANCE, DELIVERED, CANCELLED -> false;
        };
    }
}