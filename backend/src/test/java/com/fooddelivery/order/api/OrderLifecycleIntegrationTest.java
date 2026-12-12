package com.fooddelivery.order.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fooddelivery.common.event.OrderAcceptedEvent;
import com.fooddelivery.common.security.CustomUserDetailsService;
import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.application.OrderTrackingService;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.application.RefundPort;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class OrderLifecycleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderService orderService;
    @Autowired private RefundRepository refundRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private JwtService jwtService;
    @Autowired private CustomUserDetailsService userDetailsService;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoSpyBean private PaymentGateway paymentGateway;
    @MockitoSpyBean private OrderTrackingService trackingService;
    @MockitoSpyBean private RefundPort refundPort;

    private UUID ownerAId;
    private UUID ownerBId;
    private UUID customerAId;
    private UUID customerBId;
    private UUID restAId;
    private UUID restBId;
    private UUID itemAId;
    private UUID itemBId;

    @BeforeEach
    void setUp() {
        refundRepository.deleteAll();
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        jdbcTemplate.update("DELETE FROM menu_categories");
        jdbcTemplate.update("DELETE FROM restaurant_opening_hours");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        User ownerA = saveUser("lc-ownerA@test.com", "Alice Owner", "9200000001", User.UserRole.RESTAURANT_OWNER);
        User ownerB = saveUser("lc-ownerB@test.com", "Bob Owner", "9200000002", User.UserRole.RESTAURANT_OWNER);
        User custA = saveUser("lc-custA@test.com", "Cara Customer", "9200000003", User.UserRole.CUSTOMER);
        User custB = saveUser("lc-custB@test.com", "Dan Customer", "9200000004", User.UserRole.CUSTOMER);

        ownerAId = ownerA.getId();
        ownerBId = ownerB.getId();
        customerAId = custA.getId();
        customerBId = custB.getId();

        restAId = saveRestaurant(ownerAId, "Rest Alpha", "rest-alpha", "9200000011");
        restBId = saveRestaurant(ownerBId, "Rest Beta", "rest-beta", "9200000012");

        itemAId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                itemAId, restAId, "Truffle Pasta", 45000L, true);

        itemBId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                itemBId, restBId, "Garden Salad", 25000L, true);

        doReturn(new PaymentGateway.PspRefund("rfnd_mock_1"))
                .when(paymentGateway).refund(anyString(), anyLong());
    }

    @Test
    @WithMockUser(username = "lc-ownerA@test.com", roles = {"RESTAURANT_OWNER"})
    void ownerBoardAndHappyPathTransitions_succeedAndEmitAfterCommitSse() throws Exception {
        Order unpaid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PENDING_PAYMENT, null);
        Order unpaidCancelled = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.CANCELLED, null);
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());

        // Board hides PENDING_PAYMENT and unpaid CANCELLED orders
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(paid.getId().toString()))
                .andExpect(jsonPath("$.content[0].customerFirstName").value("Cara"))
                .andExpect(jsonPath("$.content[0].deliveryAddress").value("123 Main St"))
                .andExpect(jsonPath("$.content[0].status").value("PAID"));

        // PENDING_PAYMENT query filter returns empty
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/orders?status=PENDING_PAYMENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        // Unpaid order cannot be acted on by owner
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + unpaid.getId() + "/accept"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + unpaidCancelled.getId() + "/accept"))
                .andExpect(status().isConflict());

        // PAID -> ACCEPTED
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.acceptedAt").isNotEmpty());
        verify(trackingService).emitStatus(eq(paid.getId()), eq(OrderStatus.ACCEPTED), anyString());

        // Repeat accept -> 409; skip to ready -> 409
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/accept"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/ready"))
                .andExpect(status().isConflict());

        // ACCEPTED -> PREPARING
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/preparing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREPARING"))
                .andExpect(jsonPath("$.preparingAt").isNotEmpty());
        verify(trackingService).emitStatus(eq(paid.getId()), eq(OrderStatus.PREPARING), anyString());

        // PREPARING -> READY
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.readyAt").isNotEmpty());
        verify(trackingService).emitStatus(eq(paid.getId()), eq(OrderStatus.READY), anyString());
    }

    @Test
    @WithMockUser(username = "lc-ownerA@test.com", roles = {"RESTAURANT_OWNER"})
    void rejectOrder_validatesReason_createsRefund_andForbidsInvalidStates() throws Exception {
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());

        // Blank reason -> 400
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());

        // Over 300 chars -> 400
        String tooLong = "x".repeat(301);
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());

        // Valid reject -> 200 CANCELLED + refund processed
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Out of truffle oil\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.rejectionReason").value("Out of truffle oil"));

        var refund = refundRepository.findByOrderId(paid.getId()).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.PROCESSED);
        assertThat(refund.getReason()).isEqualTo("Out of truffle oil");

        // Rejecting again -> 409
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Again\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "lc-custA@test.com", roles = {"CUSTOMER"})
    void customerCancel_handlesUnpaidPaidAndNonCancellableOrders() throws Exception {
        Order unpaid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PENDING_PAYMENT, null);
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
        Order accepted = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.ACCEPTED, Instant.now());

        // Unpaid cancel: no refund row
        mockMvc.perform(post("/api/v1/orders/" + unpaid.getId() + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(refundRepository.findByOrderId(unpaid.getId())).isEmpty();

        // Paid cancel: refund row created & processed
        mockMvc.perform(post("/api/v1/orders/" + paid.getId() + "/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Ordered wrong address\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(refundRepository.findByOrderId(paid.getId())).isPresent()
                .get().extracting(r -> r.getStatus()).isEqualTo(RefundStatus.PROCESSED);

        // Accepted cancel -> 409
        mockMvc.perform(post("/api/v1/orders/" + accepted.getId() + "/cancel"))
                .andExpect(status().isConflict());
    }

    @Test
    void securityAndCrossTenantControls_enforcedInBothDirections() throws Exception {
        Order orderA = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
        Order orderB = saveOrder(customerBId, restBId, itemBId, "Garden Salad", OrderStatus.PAID, Instant.now());

        String ownerAToken = tokenFor("lc-ownerA@test.com");
        String ownerBToken = tokenFor("lc-ownerB@test.com");
        String custAToken = tokenFor("lc-custA@test.com");
        String custBToken = tokenFor("lc-custB@test.com");

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/orders"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/accept"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/orders/" + orderA.getId() + "/cancel"))
                .andExpect(status().isUnauthorized());

        // Wrong role -> 403
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/orders")
                        .header("Authorization", "Bearer " + custAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/accept")
                        .header("Authorization", "Bearer " + custAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders/" + orderA.getId() + "/cancel")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isForbidden());

        // Owner B on A's restaurant and orders -> 404
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/orders")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/reject")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cross tenant\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/preparing")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderA.getId() + "/ready")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Owner A using own restaurant with B's order -> 404; Owner B using A's order under rest B -> 404
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + orderB.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restBId + "/orders/" + orderA.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Customer B cancelling Customer A's order -> 404; Customer A cancelling B's -> 404
        mockMvc.perform(post("/api/v1/orders/" + orderA.getId() + "/cancel")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/orders/" + orderB.getId() + "/cancel")
                        .header("Authorization", "Bearer " + custAToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentCancelVsAcceptRace_allowsExactlyOneWinner() throws Exception {
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
        String ownerAToken = tokenFor("lc-ownerA@test.com");
        String custAToken = tokenFor("lc-custA@test.com");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> cancelTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/orders/" + paid.getId() + "/cancel")
                            .header("Authorization", "Bearer " + custAToken))
                    .andReturn().getResponse().getStatus();
        };
        Callable<Integer> acceptTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/accept")
                            .header("Authorization", "Bearer " + ownerAToken))
                    .andReturn().getResponse().getStatus();
        };

        Future<Integer> cancelFuture = pool.submit(cancelTask);
        Future<Integer> acceptFuture = pool.submit(acceptTask);
        ready.await();
        start.countDown();

        int cancelStatus = cancelFuture.get();
        int acceptStatus = acceptFuture.get();
        pool.shutdown();

        assertThat(List.of(cancelStatus, acceptStatus)).containsExactlyInAnyOrder(200, 409);

        Order finalOrder = orderRepository.findById(paid.getId()).orElseThrow();
        if (cancelStatus == 200) {
            assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            assertThat(refundRepository.findByOrderId(paid.getId())).isPresent();
        } else {
            assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
            assertThat(refundRepository.findByOrderId(paid.getId())).isEmpty();
        }
    }

    @Test
    void concurrentCancelVsAcceptRace_repeated20Times_hasZeroFlakiness() throws Exception {
        String ownerAToken = tokenFor("lc-ownerA@test.com");
        String custAToken = tokenFor("lc-custA@test.com");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 20; i++) {
                Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);

                Callable<Integer> cancelTask = () -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/orders/" + paid.getId() + "/cancel")
                                    .header("Authorization", "Bearer " + custAToken))
                            .andReturn().getResponse().getStatus();
                };
                Callable<Integer> acceptTask = () -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/accept")
                                    .header("Authorization", "Bearer " + ownerAToken))
                            .andReturn().getResponse().getStatus();
                };

                Future<Integer> cancelFuture = pool.submit(cancelTask);
                Future<Integer> acceptFuture = pool.submit(acceptTask);
                ready.await();
                start.countDown();

                int cancelStatus = cancelFuture.get();
                int acceptStatus = acceptFuture.get();
                assertThat(List.of(cancelStatus, acceptStatus))
                        .as("Iteration %d", i)
                        .containsExactlyInAnyOrder(200, 409);

                Order finalOrder = orderRepository.findById(paid.getId()).orElseThrow();
                if (cancelStatus == 200) {
                    assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
                    assertThat(refundRepository.findByOrderId(paid.getId())).isPresent();
                } else {
                    assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
                    assertThat(refundRepository.findByOrderId(paid.getId())).isEmpty();
                }
            }
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void forbiddenAndRepeatedTransitions_return409AcrossAllOwnerAndCustomerEndpoints() throws Exception {
        String ownerAToken = tokenFor("lc-ownerA@test.com");
        String custAToken = tokenFor("lc-custA@test.com");
        Order pending = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PENDING_PAYMENT, null);
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
        Order accepted = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.ACCEPTED, Instant.now());
        Order preparing = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PREPARING, Instant.now());
        Order ready = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.READY, Instant.now());
        Order cancelled = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.CANCELLED, Instant.now());

        // Owner acting on PENDING_PAYMENT -> all 409
        for (String action : List.of("accept", "preparing", "ready")) {
            mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + pending.getId() + "/" + action)
                            .header("Authorization", "Bearer " + ownerAToken))
                    .andExpect(status().isConflict());
        }
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + pending.getId() + "/reject")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Unpaid\"}"))
                .andExpect(status().isConflict());

        // PAID -> preparing, ready -> 409
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/preparing")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + paid.getId() + "/ready")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());

        // ACCEPTED -> accept, reject, ready -> 409
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + accepted.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + accepted.getId() + "/reject")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Late\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + accepted.getId() + "/ready")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());

        // PREPARING -> accept, reject, preparing -> 409
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + preparing.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + preparing.getId() + "/reject")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Late\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + preparing.getId() + "/preparing")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isConflict());

        // READY & CANCELLED -> all owner actions 409
        for (Order terminal : List.of(ready, cancelled)) {
            for (String action : List.of("accept", "preparing", "ready")) {
                mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + terminal.getId() + "/" + action)
                                .header("Authorization", "Bearer " + ownerAToken))
                        .andExpect(status().isConflict());
            }
            mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/orders/" + terminal.getId() + "/reject")
                            .header("Authorization", "Bearer " + ownerAToken)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Done\"}"))
                    .andExpect(status().isConflict());
        }

        // Customer cancel forbidden in ACCEPTED, PREPARING, READY, CANCELLED -> 409
        for (Order nonCancelable : List.of(accepted, preparing, ready, cancelled)) {
            mockMvc.perform(post("/api/v1/orders/" + nonCancelable.getId() + "/cancel")
                            .header("Authorization", "Bearer " + custAToken))
                    .andExpect(status().isConflict());
        }
    }

    @Test
    @WithMockUser(username = "lc-ownerA@test.com", roles = {"RESTAURANT_OWNER"})
    void rejectRollback_keepsOrderPaid_andEmitsNoSseEvent() {
        Order paid = saveOrder(customerAId, restAId, itemAId, "Truffle Pasta", OrderStatus.PAID, Instant.now());
        Mockito.doThrow(new RuntimeException("Forced refund DB failure"))
                .when(refundPort).createPendingRefund(eq(paid.getId()), anyLong(), anyString());

        assertThatThrownBy(() -> orderService.rejectOrder(restAId, paid.getId(), "Boom"))
                .isInstanceOf(RuntimeException.class);

        verify(trackingService, never()).emitStatus(eq(paid.getId()), any(), any());
        assertThat(orderRepository.findById(paid.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void rolledBackTransaction_doesNotEmitSseStatusUpdate() {
        UUID orderId = UUID.randomUUID();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new OrderAcceptedEvent(orderId, restAId, customerAId, Instant.now()));
            throw new IllegalStateException("Simulated rollback");
        })).isInstanceOf(IllegalStateException.class);

        verify(trackingService, never()).emitStatus(eq(orderId), any(), any());
    }

    private String tokenFor(String email) {
        return jwtService.generateToken(userDetailsService.loadUserByUsername(email));
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed");
        user.setFullName(fullName);
        user.setPhone(phone);
        user.setRole(role);
        return userRepository.save(user);
    }

    private UUID saveRestaurant(UUID ownerUserId, String name, String slug, String phone) {
        Restaurant r = new Restaurant();
        r.setOwnerUserId(ownerUserId);
        r.setName(name);
        r.setSlug(slug);
        r.setPhone(phone);
        r.setAddressLine("10 Test St");
        r.setLatitude(BigDecimal.valueOf(12.9716));
        r.setLongitude(BigDecimal.valueOf(77.5946));
        r.setPrepTimeMinutes(25);
        r.setDeliveryRadiusMeters(5000);
        r.setStatus(RestaurantStatus.ACTIVE);
        r.setPaused(false);
        return restaurantRepository.save(r).getId();
    }

    private Order saveOrder(
            UUID customerId,
            UUID restaurantId,
            UUID itemId,
            String itemName,
            OrderStatus status,
            Instant paidAt
    ) {
        Order order = new Order();
        order.setCustomerUserId(customerId);
        order.setRestaurantId(restaurantId);
        order.setStatus(status);
        order.setTotalAmountInCents(45000L);
        order.setDeliveryAddress("123 Main St");
        order.setPaidAt(paidAt);
        order.setPspPaymentId(paidAt != null ? "pay_" + UUID.randomUUID().toString().substring(0, 10) : null);
        order.addItem(OrderItem.snapshot(order, itemId, itemName, 45000L, 1));
        return orderRepository.save(order);
    }
}
