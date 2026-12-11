package com.fooddelivery.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

    private record Transition(OrderStatus from, OrderStatus to) {
    }

    private static final Set<Transition> ALLOWED_PHASE3_TRANSITIONS = Set.of(
            new Transition(OrderStatus.PENDING_PAYMENT, OrderStatus.PAID),
            new Transition(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED),
            new Transition(OrderStatus.PAID, OrderStatus.ACCEPTED),
            new Transition(OrderStatus.PAID, OrderStatus.CANCELLED),
            new Transition(OrderStatus.ACCEPTED, OrderStatus.PREPARING),
            new Transition(OrderStatus.PREPARING, OrderStatus.READY),
            new Transition(OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY),
            new Transition(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED)
    );

    @Test
    void stateMatrix_allowsOnlyDefinedTransitions_andForbidsAllOthers() {
        for (OrderStatus from : OrderStatus.values()) {
            assertThat(from.canTransitionTo(null)).isFalse();
            for (OrderStatus to : OrderStatus.values()) {
                boolean expected = ALLOWED_PHASE3_TRANSITIONS.contains(new Transition(from, to));
                assertThat(from.canTransitionTo(to))
                        .as("Transition %s -> %s", from, to)
                        .isEqualTo(expected);
            }
        }
    }

    @Test
    void happyPathTransitions_setTimestampsAndAdvanceStatus() {
        Order order = newOrder(OrderStatus.PENDING_PAYMENT);
        Instant t1 = Instant.parse("2026-01-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T10:01:00Z");
        Instant t3 = Instant.parse("2026-01-01T10:02:00Z");
        Instant t4 = Instant.parse("2026-01-01T10:10:00Z");

        assertThat(order.markPaid("pay_1", t1)).isTrue();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPspPaymentId()).isEqualTo("pay_1");
        assertThat(order.getPaidAt()).isEqualTo(t1);

        order.accept(t2);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.getAcceptedAt()).isEqualTo(t2);

        order.markPreparing(t3);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
        assertThat(order.getPreparingAt()).isEqualTo(t3);

        order.markReady(t4);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.READY);
        assertThat(order.getReadyAt()).isEqualTo(t4);
    }

    @Test
    void reject_enforcesPaidStatusAndValidReason() {
        Instant now = Instant.now();
        Order paid = newOrder(OrderStatus.PAID);
        assertThatThrownBy(() -> paid.reject("   ", now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paid.reject("x".repeat(301), now))
                .isInstanceOf(IllegalArgumentException.class);

        paid.reject("  Kitchen closed early  ", now);
        assertThat(paid.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(paid.getRejectionReason()).isEqualTo("Kitchen closed early");
        assertThat(paid.getCancelledAt()).isEqualTo(now);

        for (OrderStatus nonPaid : OrderStatus.values()) {
            if (nonPaid == OrderStatus.PAID) {
                continue;
            }
            Order other = newOrder(nonPaid);
            assertThatThrownBy(() -> other.reject("Out of stock", now))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void cancel_allowsPendingPaymentOrPaid_andForbidsLaterStates() {
        Instant now = Instant.now();
        Order pending = newOrder(OrderStatus.PENDING_PAYMENT);
        pending.cancel(now);
        assertThat(pending.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(pending.getCancelledAt()).isEqualTo(now);

        Order paid = newOrder(OrderStatus.PAID);
        paid.cancel(now);
        assertThat(paid.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        for (OrderStatus status : OrderStatus.values()) {
            if (status == OrderStatus.PENDING_PAYMENT || status == OrderStatus.PAID) {
                continue;
            }
            Order order = newOrder(status);
            assertThatThrownBy(() -> order.cancel(now))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void acceptPreparingReady_rejectInvalidSourceStatuses() {
        Instant now = Instant.now();
        for (OrderStatus status : OrderStatus.values()) {
            if (status != OrderStatus.PAID) {
                Order order = newOrder(status);
                assertThatThrownBy(() -> order.accept(now)).isInstanceOf(IllegalStateException.class);
            }
            if (status != OrderStatus.ACCEPTED) {
                Order order = newOrder(status);
                assertThatThrownBy(() -> order.markPreparing(now)).isInstanceOf(IllegalStateException.class);
            }
            if (status != OrderStatus.PREPARING) {
                Order order = newOrder(status);
                assertThatThrownBy(() -> order.markReady(now)).isInstanceOf(IllegalStateException.class);
            }
        }
    }

    private static Order newOrder(OrderStatus status) {
        Order order = new Order();
        order.setCustomerUserId(UUID.randomUUID());
        order.setRestaurantId(UUID.randomUUID());
        order.setStatus(status);
        order.setTotalAmountInCents(1000L);
        order.setDeliveryAddress("123 Main St");
        return order;
    }
}
