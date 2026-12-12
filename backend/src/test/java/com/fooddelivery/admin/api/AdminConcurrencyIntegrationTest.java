package com.fooddelivery.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.delivery.application.DispatchService;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class AdminConcurrencyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private DispatchService dispatchService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private PaymentGateway paymentGateway;

    private String adminToken;
    private String driverToken;
    private UUID restaurantId;
    private UUID customerId;
    private DeliveryPartner driver1;
    private DeliveryPartner driver2;

    @BeforeEach
    void setUp() {
        cleanAll();
        User admin = saveUser("ac-adm@test.com", "Admin", "5100000001", User.UserRole.ADMIN);
        User owner = saveUser("ac-own@test.com", "Owner", "5100000002", User.UserRole.RESTAURANT_OWNER);
        User cust = saveUser("ac-cust@test.com", "Customer", "5100000003", User.UserRole.CUSTOMER);
        customerId = cust.getId();

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Race Kitchen");
        rest.setSlug("race-kitchen");
        rest.setPhone("5100000099");
        rest.setAddressLine("1 Race St");
        rest.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        rest.setStatus(RestaurantStatus.ACTIVE);
        restaurantId = restaurantRepository.save(rest).getId();

        User drvUser1 = saveUser("ac-d1@test.com", "Driver 1", "5100000010", User.UserRole.DRIVER);
        driver1 = new DeliveryPartner();
        driver1.setUserId(drvUser1.getId());
        driver1.setVehicleType("BIKE");
        driver1.setLicenseNumber("KA-R1");
        driver1.setStatus(DeliveryPartnerStatus.ONLINE);
        driver1.updateLocation(12.9716, 77.5946, Instant.now());
        driver1.setAvailableSince(Instant.now().minusSeconds(120));
        driver1 = deliveryPartnerRepository.save(driver1);

        User drvUser2 = saveUser("ac-d2@test.com", "Driver 2", "5100000011", User.UserRole.DRIVER);
        driver2 = new DeliveryPartner();
        driver2.setUserId(drvUser2.getId());
        driver2.setVehicleType("BIKE");
        driver2.setLicenseNumber("KA-R2");
        driver2.setStatus(DeliveryPartnerStatus.ONLINE);
        driver2.updateLocation(12.9750, 77.5946, Instant.now());
        driver2.setAvailableSince(Instant.now().minusSeconds(60));
        driver2 = deliveryPartnerRepository.save(driver2);

        adminToken = tokenFor(admin);
        driverToken = tokenFor(drvUser1);

        doReturn(new PaymentGateway.PspRefund("rfnd_ac_1"))
                .when(paymentGateway).refund(any(), org.mockito.ArgumentMatchers.anyLong());
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        jdbcTemplate.update("DELETE FROM admin_audit_logs");
        deliveryRepository.deleteAll();
        deliveryPartnerRepository.deleteAll();
        refundRepository.deleteAll();
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        jdbcTemplate.update("DELETE FROM menu_categories");
        jdbcTemplate.update("DELETE FROM restaurant_opening_hours");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();
    }

    @Test
    void concurrentForceCancelVsDriverPickup_allowsExactlyOneWinner() throws Exception {
        Order order = saveReadyOrder();
        assertThat(dispatchService.dispatchOrder(order.getId())).isTrue();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Future<Integer> cancelFuture = pool.submit(() -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/admin/orders/" + order.getId() + "/force-cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"Race cancel\"}"))
                    .andReturn().getResponse().getStatus();
        });
        Future<Integer> pickupFuture = pool.submit(() -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/pickup")
                            .header("Authorization", "Bearer " + driverToken))
                    .andReturn().getResponse().getStatus();
        });

        ready.await();
        start.countDown();
        int cancelStatus = cancelFuture.get();
        int pickupStatus = pickupFuture.get();
        pool.shutdown();

        assertThat(List.of(cancelStatus, pickupStatus)).containsExactlyInAnyOrder(200, 409);

        Order finalOrder = orderRepository.findById(order.getId()).orElseThrow();
        if (cancelStatus == 200) {
            assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            assertThat(refundRepository.findByOrderId(order.getId())).isPresent();
        } else {
            assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
            assertThat(refundRepository.findByOrderId(order.getId())).isEmpty();
        }
    }

    @Test
    void concurrentReleaseDriverVsDispatchRetry_noDoubleAssignmentOrOrphanBusyDriver() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 20; round++) {
                driver1 = deliveryPartnerRepository.findById(driver1.getId()).orElseThrow();
                driver1.setStatus(DeliveryPartnerStatus.ONLINE);
                driver1.updateLocation(12.9716, 77.5946, Instant.now());
                driver1.setAvailableSince(Instant.now().minusSeconds(120));
                deliveryPartnerRepository.saveAndFlush(driver1);

                driver2 = deliveryPartnerRepository.findById(driver2.getId()).orElseThrow();
                driver2.setStatus(DeliveryPartnerStatus.ONLINE);
                driver2.updateLocation(12.9750, 77.5946, Instant.now());
                driver2.setAvailableSince(Instant.now().minusSeconds(60));
                deliveryPartnerRepository.saveAndFlush(driver2);

                Order order = saveReadyOrder();
                assertThat(dispatchService.dispatchOrder(order.getId())).isTrue();

                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);

                int roundNum = round;
                Future<Integer> releaseFuture = pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/admin/orders/" + order.getId() + "/release-driver")
                                    .header("Authorization", "Bearer " + adminToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"reason\":\"Slow arrival round " + roundNum + "\"}"))
                            .andReturn().getResponse().getStatus();
                });
                Future<Integer> dispatchFuture = pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return dispatchService.retryUnassignedReadyOrders();
                });

                ready.await();
                start.countDown();
                assertThat(releaseFuture.get()).isEqualTo(200);
                dispatchFuture.get();

                var deliveries = deliveryRepository.findByOrderId(order.getId()).stream().toList();
                assertThat(deliveries).hasSize(1);
                Order finalOrder = orderRepository.findById(order.getId()).orElseThrow();
                assertThat(finalOrder.getDeliveryPartnerId()).isEqualTo(deliveries.get(0).getDriverUserId());

                long busyCount = deliveryPartnerRepository.findAll().stream()
                        .filter(p -> p.getStatus() == DeliveryPartnerStatus.BUSY)
                        .count();
                assertThat(busyCount).isEqualTo(1);

                // Clean order & delivery before next round
                deliveryRepository.deleteAll();
                orderRepository.deleteAll();
            }
        } finally {
            pool.shutdown();
        }
    }

    private Order saveReadyOrder() {
        Order o = new Order();
        o.setCustomerUserId(customerId);
        o.setRestaurantId(restaurantId);
        o.setStatus(OrderStatus.READY);
        o.setTotalAmountInCents(35000L);
        o.setDeliveryAddress("10 Race Rd");
        o.setPaidAt(Instant.now().minusSeconds(200));
        o.setPspPaymentId("pay_race_1");
        o.setReadyAt(Instant.now());
        return orderRepository.save(o);
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash("hashed");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private String tokenFor(User u) {
        var details = new org.springframework.security.core.userdetails.User(
                u.getEmail(),
                u.getPasswordHash(),
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + u.getRole().name()))
        );
        return jwtService.generateToken(details);
    }
}
