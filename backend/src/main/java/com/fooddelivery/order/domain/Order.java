package com.fooddelivery.order.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.common.persistence.BaseAuditedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Order extends BaseAuditedEntity {

    @Column(name = "customer_user_id", nullable = false)
    private UUID customerUserId;

    @Column(name = "restaurant_id", nullable = false)
    private UUID restaurantId;

    @Column(name = "delivery_partner_id")
    private UUID deliveryPartnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private OrderStatus status;

    @Column(name = "total_amount_in_cents", nullable = false)
    private Long totalAmountInCents;

    @Column(name = "delivery_address", nullable = false, columnDefinition = "TEXT")
    private String deliveryAddress;

    @Column(name = "psp_order_id", length = 64)
    private String pspOrderId;

    @Column(name = "psp_payment_id", length = 64)
    private String pspPaymentId;

    @Column(name = "rejection_reason", length = 300)
    private String rejectionReason;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "preparing_at")
    private Instant preparingAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    public void addItem(OrderItem item) {
        items.add(item);
    }

    public boolean markPaid() {
        return markPaid(null, Instant.now());
    }

    public boolean markPaid(String pspPaymentId, Instant now) {
        if (status != OrderStatus.PENDING_PAYMENT) {
            return false;
        }
        status = OrderStatus.PAID;
        if (pspPaymentId != null && !pspPaymentId.isBlank() && this.pspPaymentId == null) {
            this.pspPaymentId = pspPaymentId;
        }
        if (this.paidAt == null) {
            this.paidAt = now != null ? now : Instant.now();
        }
        return true;
    }

    public void accept(Instant now) {
        requireTransition(OrderStatus.ACCEPTED);
        this.status = OrderStatus.ACCEPTED;
        this.acceptedAt = now != null ? now : Instant.now();
    }

    public void reject(String reason, Instant now) {
        if (status != OrderStatus.PAID) {
            throw new IllegalStateException("Cannot reject order in status " + status);
        }
        if (reason == null || reason.isBlank() || reason.trim().length() > 300) {
            throw new IllegalArgumentException("Rejection reason must be between 1 and 300 characters");
        }
        this.status = OrderStatus.CANCELLED;
        this.rejectionReason = reason.trim();
        this.cancelledAt = now != null ? now : Instant.now();
    }

    public void markPreparing(Instant now) {
        requireTransition(OrderStatus.PREPARING);
        this.status = OrderStatus.PREPARING;
        this.preparingAt = now != null ? now : Instant.now();
    }

    public void markReady(Instant now) {
        requireTransition(OrderStatus.READY);
        this.status = OrderStatus.READY;
        this.readyAt = now != null ? now : Instant.now();
    }

    public void cancel(Instant now) {
        if (status != OrderStatus.PENDING_PAYMENT && status != OrderStatus.PAID) {
            throw new IllegalStateException("Cannot cancel order in status " + status);
        }
        this.status = OrderStatus.CANCELLED;
        this.cancelledAt = now != null ? now : Instant.now();
    }

    private void requireTransition(OrderStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("Invalid order status transition from " + status + " to " + target);
        }
    }
}
