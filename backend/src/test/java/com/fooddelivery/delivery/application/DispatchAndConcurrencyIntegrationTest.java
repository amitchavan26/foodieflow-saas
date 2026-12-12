package com.fooddelivery.delivery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.domain.DeliveryStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.application.OrderTrackingService;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
class DispatchAndConcurrencyIntegrationTest {

    @Autowired private DispatchService dispatchService;
    @Autowired private DriverService driverService;
    @Autowired private OrderService orderService;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private OrderTrackingService trackingService;

    private UUID restaurantId;
    private UUID customerId;

    @BeforeEach
    void setUp() {
        cleanAll();
        User owner = saveUser("disp-owner@test.com", "Disp Owner", "6100000001", User.UserRole.RESTAURANT_OWNER);
        User cust = saveUser("disp-cust@test.com", "Disp Customer", "6100000002", User.UserRole.CUSTOMER);
        customerId = cust.getId();

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Central Kitchen");
        rest.setSlug("central-kitchen");
        rest.setPhone("6100000099");
        rest.setAddressLine("100 Central Ave");
        rest.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        rest.setStatus(RestaurantStatus.ACTIVE);
        rest.setPaused(false);
        rest.setPrepTimeMinutes(20);
        rest.setDeliveryRadiusMeters(5000);
        restaurantId = restaurantRepository.save(rest).getId();
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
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
    void dispatchSelection_nearestWins_tieBreaksByAvailableSince_excludesStaleAndOutOfRange() {
        Instant now = Instant.now();
        // Far driver (3.5 km north)
        DeliveryPartner far = saveOnlineDriver("drv-far@test.com", "Far Driver", "6100000010",
                13.0030, 77.5946, now.minusSeconds(20), now.minusSeconds(500));
        // Stale driver right at restaurant (600s > 300s max age)
        saveOnlineDriver("drv-stale@test.com", "Stale Driver", "6100000011",
                12.9716, 77.5946, now.minusSeconds(600), now.minusSeconds(600));
        // Out of range driver (> 15 km away, ~22 km south)
        saveOnlineDriver("drv-oor@test.com", "OutOfRange Driver", "6100000012",
                12.7700, 77.5946, now.minusSeconds(10), now.minusSeconds(600));
        // Suspended driver right at restaurant -> must never be dispatched
        DeliveryPartner suspended = saveOnlineDriver("drv-susp@test.com", "Suspended Driver", "6100000015",
                12.9716, 77.5946, now.minusSeconds(5), now.minusSeconds(700));
        suspended.setStatus(DeliveryPartnerStatus.SUSPENDED);
        deliveryPartnerRepository.save(suspended);
        // Two equidistant near drivers (~0.5 km), one idle earlier
        DeliveryPartner nearNewerIdle = saveOnlineDriver("drv-near2@test.com", "Near Newer", "6100000013",
                12.9760, 77.5946, now.minusSeconds(15), now.minusSeconds(100));
        DeliveryPartner nearOlderIdle = saveOnlineDriver("drv-near1@test.com", "Near Older", "6100000014",
                12.9760, 77.5946, now.minusSeconds(15), now.minusSeconds(400));

        Order order1 = saveOrder(OrderStatus.READY, now.minusSeconds(30));
        assertThat(dispatchService.dispatchOrder(order1.getId())).isTrue();

        Order reloaded1 = orderRepository.findById(order1.getId()).orElseThrow();
        assertThat(reloaded1.getDeliveryPartnerId()).isEqualTo(nearOlderIdle.getUserId());

        // Second READY order gets the remaining equidistant near driver (not stale or out-of-range)
        Order order2 = saveOrder(OrderStatus.READY, now.minusSeconds(20));
        assertThat(dispatchService.dispatchOrder(order2.getId())).isTrue();
        assertThat(orderRepository.findById(order2.getId()).orElseThrow().getDeliveryPartnerId())
                .isEqualTo(nearNewerIdle.getUserId());

        // Third READY order gets far (still within 15km)
        Order order3 = saveOrder(OrderStatus.READY, now.minusSeconds(10));
        assertThat(dispatchService.dispatchOrder(order3.getId())).isTrue();
        assertThat(orderRepository.findById(order3.getId()).orElseThrow().getDeliveryPartnerId())
                .isEqualTo(far.getUserId());

        // Fourth READY order finds no eligible driver (stale & out-of-range excluded) -> stays READY!
        Order order4 = saveOrder(OrderStatus.READY, now);
        assertThat(dispatchService.dispatchOrder(order4.getId())).isFalse();
        Order reloaded4 = orderRepository.findById(order4.getId()).orElseThrow();
        assertThat(reloaded4.getStatus()).isEqualTo(OrderStatus.READY);
        assertThat(reloaded4.getDeliveryPartnerId()).isNull();
        assertThat(deliveryRepository.findByOrderId(order4.getId())).isEmpty();
    }

    @Test
    void noDriverInitially_staysReady_andLaterGoOnlineAndLocationPingAssignsOldestFirst() {
        Instant now = Instant.now();
        Order older = saveOrder(OrderStatus.READY, now.minusSeconds(120));
        Order newer = saveOrder(OrderStatus.READY, now.minusSeconds(30));

        assertThat(dispatchService.dispatchOrder(older.getId())).isFalse();
        assertThat(dispatchService.dispatchOrder(newer.getId())).isFalse();

        // Driver starts OFFLINE with stale/missing location, goes ONLINE, then pings location
        User drvUser = saveUser("drv-late@test.com", "Late Driver", "6100000020", User.UserRole.DRIVER);
        DeliveryPartner partner = new DeliveryPartner();
        partner.setUserId(drvUser.getId());
        partner.setVehicleType("BIKE");
        partner.setLicenseNumber("KA01LATE");
        partner.setStatus(DeliveryPartnerStatus.OFFLINE);
        deliveryPartnerRepository.save(partner);

        driverService.updateAvailability(drvUser.getId(), true);
        // No location yet -> both stay READY
        assertThat(orderRepository.findById(older.getId()).orElseThrow().getDeliveryPartnerId()).isNull();

        // Location ping triggers immediate dispatch of OLDEST READY order!
        driverService.updateLocation(drvUser.getId(), 12.9718, 77.5948);
        assertThat(orderRepository.findById(older.getId()).orElseThrow().getDeliveryPartnerId()).isEqualTo(drvUser.getId());
        assertThat(orderRepository.findById(newer.getId()).orElseThrow().getDeliveryPartnerId()).isNull();
    }

    @Test
    void restaurantWithNullLocation_cannotDispatchAndStaysReady() {
        Instant now = Instant.now();
        jdbcTemplate.update("UPDATE restaurants SET location = NULL WHERE id = ?", restaurantId);
        DeliveryPartner drv = saveOnlineDriver("drv-loc@test.com", "Loc Driver", "6100000021",
                12.9716, 77.5946, now, now.minusSeconds(100));

        Order readyOrder = saveOrder(OrderStatus.READY, now);
        assertThat(dispatchService.dispatchOrder(readyOrder.getId())).isFalse();
        assertThat(orderRepository.findById(readyOrder.getId()).orElseThrow().getDeliveryPartnerId()).isNull();
        assertThat(deliveryPartnerRepository.findById(drv.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryPartnerStatus.ONLINE);
    }

    @Test
    @WithMockUser(username = "disp-owner@test.com", roles = {"RESTAURANT_OWNER"})
    void markReady_afterCommit_triggersAutomaticDispatchAndSseLifecycleInOrder() {
        Instant now = Instant.now();
        DeliveryPartner drv = saveOnlineDriver("drv-sse@test.com", "Vikram Rider", "6100000022",
                12.9717, 77.5947, now, now.minusSeconds(100));
        Order preparing = saveOrder(OrderStatus.PREPARING, null);

        orderService.markReady(restaurantId, preparing.getId());

        Order reloaded = orderRepository.findById(preparing.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(OrderStatus.READY);
        assertThat(reloaded.getDeliveryPartnerId()).isEqualTo(drv.getUserId());

        var orderVerifier = inOrder(trackingService);
        orderVerifier.verify(trackingService).emitStatus(
                eq(preparing.getId()),
                eq(OrderStatus.READY),
                eq("Your order is ready for pickup."));
        orderVerifier.verify(trackingService).emitStatus(
                eq(preparing.getId()),
                eq(OrderStatus.READY),
                eq("Vikram has been assigned and is heading to the restaurant."));

        driverService.pickupOrder(drv.getUserId(), preparing.getId());
        orderVerifier.verify(trackingService).emitStatus(eq(preparing.getId()), eq(OrderStatus.OUT_FOR_DELIVERY), any());

        driverService.deliverOrder(drv.getUserId(), preparing.getId());
        orderVerifier.verify(trackingService).emitStatus(eq(preparing.getId()), eq(OrderStatus.DELIVERED), any());
    }

    @Test
    @WithMockUser(username = "disp-owner@test.com", roles = {"RESTAURANT_OWNER"})
    void markReady_withNoDriver_emitsOnlyReadyForPickup() {
        Order preparing = saveOrder(OrderStatus.PREPARING, null);

        orderService.markReady(restaurantId, preparing.getId());

        Order reloaded = orderRepository.findById(preparing.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(OrderStatus.READY);
        assertThat(reloaded.getDeliveryPartnerId()).isNull();
        verify(trackingService).emitStatus(
                eq(preparing.getId()),
                eq(OrderStatus.READY),
                eq("Your order is ready for pickup."));
        verify(trackingService, never()).emitStatus(
                eq(preparing.getId()),
                eq(OrderStatus.READY),
                eq("Your driver has been assigned and is heading to the restaurant."));
    }

    @Test
    void deliverOrder_whenWaitingReadyOrderExists_assignsItImmediately() {
        Instant now = Instant.now();
        DeliveryPartner drv = saveOnlineDriver("drv-wait@test.com", "Relay Rider", "6100000023",
                12.9717, 77.5947, now, now.minusSeconds(200));
        Order first = saveOrder(OrderStatus.READY, now.minusSeconds(20));
        assertThat(dispatchService.dispatchOrder(first.getId())).isTrue();

        Order waiting = saveOrder(OrderStatus.READY, now.minusSeconds(10));
        assertThat(dispatchService.dispatchOrder(waiting.getId())).isFalse();
        assertThat(orderRepository.findById(waiting.getId()).orElseThrow().getDeliveryPartnerId()).isNull();

        driverService.pickupOrder(drv.getUserId(), first.getId());
        driverService.deliverOrder(drv.getUserId(), first.getId());

        Order waitingReloaded = orderRepository.findById(waiting.getId()).orElseThrow();
        assertThat(waitingReloaded.getDeliveryPartnerId()).isEqualTo(drv.getUserId());
        assertThat(deliveryPartnerRepository.findById(drv.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryPartnerStatus.BUSY);
    }

    @Test
    void dispatchSelection_deterministicIdTieBreak_whenDistanceAndAvailableSinceEqual() {
        Instant fixedAvail = Instant.parse("2026-01-01T10:00:00Z");
        Instant now = Instant.now();
        DeliveryPartner d1 = saveOnlineDriver("tie-1@test.com", "Tie One", "6100000024",
                12.9750, 77.5946, now, fixedAvail);
        DeliveryPartner d2 = saveOnlineDriver("tie-2@test.com", "Tie Two", "6100000025",
                12.9750, 77.5946, now, fixedAvail);

        UUID expectedWinnerUserId = d1.getId().toString().compareTo(d2.getId().toString()) <= 0
                ? d1.getUserId()
                : d2.getUserId();

        Order readyOrder = saveOrder(OrderStatus.READY, now);
        assertThat(dispatchService.dispatchOrder(readyOrder.getId())).isTrue();
        assertThat(orderRepository.findById(readyOrder.getId()).orElseThrow().getDeliveryPartnerId())
                .isEqualTo(expectedWinnerUserId);
    }

    @Test
    void concurrentDispatch_10ThreadsSameOrder_assignsExactlyOneDeliveryAndOneBusyDriver() throws Exception {
        Instant now = Instant.now();
        DeliveryPartner d1 = saveOnlineDriver("c10-1@test.com", "D1", "6200000001", 12.9717, 77.5947, now, now.minusSeconds(300));
        DeliveryPartner d2 = saveOnlineDriver("c10-2@test.com", "D2", "6200000002", 12.9718, 77.5948, now, now.minusSeconds(200));
        DeliveryPartner d3 = saveOnlineDriver("c10-3@test.com", "D3", "6200000003", 12.9719, 77.5949, now, now.minusSeconds(100));
        Order order = saveOrder(OrderStatus.READY, now);

        int threads = 10;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return dispatchService.dispatchOrder(order.getId());
            }));
        }
        ready.await();
        start.countDown();

        int trueCount = 0;
        for (Future<Boolean> f : futures) {
            if (Boolean.TRUE.equals(f.get())) {
                trueCount++;
            }
        }
        pool.shutdown();

        assertThat(trueCount).isEqualTo(1);
        assertThat(deliveryRepository.findAll()).hasSize(1);
        List<DeliveryPartner> busyDrivers = deliveryPartnerRepository.findAll().stream()
                .filter(p -> p.getStatus() == DeliveryPartnerStatus.BUSY)
                .toList();
        assertThat(busyDrivers).hasSize(1);
        assertThat(deliveryPartnerRepository.findAll().stream()
                .filter(p -> p.getStatus() == DeliveryPartnerStatus.ONLINE)
                .count()).isEqualTo(2);
        assertThat(List.of(d1.getUserId(), d2.getUserId(), d3.getUserId()))
                .contains(busyDrivers.get(0).getUserId());
    }

    @Test
    void concurrentDispatch_twoReadyOrdersOneDriver_assignsOneOrderAndLeavesOtherReady() throws Exception {
        Instant now = Instant.now();
        DeliveryPartner onlyDriver = saveOnlineDriver("c2o1d@test.com", "Solo", "6200000010",
                12.9717, 77.5947, now, now.minusSeconds(100));
        Order o1 = saveOrder(OrderStatus.READY, now.minusSeconds(5));
        Order o2 = saveOrder(OrderStatus.READY, now);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Boolean> f1 = pool.submit(() -> { ready.countDown(); start.await(); return dispatchService.dispatchOrder(o1.getId()); });
        Future<Boolean> f2 = pool.submit(() -> { ready.countDown(); start.await(); return dispatchService.dispatchOrder(o2.getId()); });
        ready.await();
        start.countDown();

        boolean r1 = f1.get();
        boolean r2 = f2.get();
        pool.shutdown();

        assertThat(List.of(r1, r2)).containsExactlyInAnyOrder(true, false);
        assertThat(deliveryRepository.findAll()).hasSize(1);
        assertThat(deliveryPartnerRepository.findById(onlyDriver.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryPartnerStatus.BUSY);
        long assignedOrders = orderRepository.findAll().stream()
                .filter(o -> o.getDeliveryPartnerId() != null)
                .count();
        long unassignedReady = orderRepository.findAll().stream()
                .filter(o -> o.getStatus() == OrderStatus.READY && o.getDeliveryPartnerId() == null)
                .count();
        assertThat(assignedOrders).isEqualTo(1);
        assertThat(unassignedReady).isEqualTo(1);
    }

    @Test
    void concurrentDispatch_twoOrdersTwoDrivers_noDoubleAssignment() throws Exception {
        Instant now = Instant.now();
        DeliveryPartner d1 = saveOnlineDriver("c2o2d-1@test.com", "D1", "6200000021", 12.9717, 77.5947, now, now.minusSeconds(200));
        DeliveryPartner d2 = saveOnlineDriver("c2o2d-2@test.com", "D2", "6200000022", 12.9718, 77.5948, now, now.minusSeconds(100));
        Order o1 = saveOrder(OrderStatus.READY, now.minusSeconds(5));
        Order o2 = saveOrder(OrderStatus.READY, now);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Boolean> t1 = () -> { ready.countDown(); start.await(); return dispatchService.dispatchOrder(o1.getId()); };
        Callable<Boolean> t2 = () -> { ready.countDown(); start.await(); return dispatchService.dispatchOrder(o2.getId()); };
        Future<Boolean> f1 = pool.submit(t1);
        Future<Boolean> f2 = pool.submit(t2);
        ready.await();
        start.countDown();

        assertThat(f1.get()).isTrue();
        assertThat(f2.get()).isTrue();
        pool.shutdown();

        List<Delivery> deliveries = deliveryRepository.findAll();
        assertThat(deliveries).hasSize(2);
        Set<UUID> assignedOrderIds = new HashSet<>();
        Set<UUID> assignedDriverIds = new HashSet<>();
        for (Delivery d : deliveries) {
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
            assignedOrderIds.add(d.getOrderId());
            assignedDriverIds.add(d.getDriverUserId());
        }
        assertThat(assignedOrderIds).containsExactlyInAnyOrder(o1.getId(), o2.getId());
        assertThat(assignedDriverIds).containsExactlyInAnyOrder(d1.getUserId(), d2.getUserId());
        assertThat(deliveryPartnerRepository.findById(d1.getId()).orElseThrow().getStatus()).isEqualTo(DeliveryPartnerStatus.BUSY);
        assertThat(deliveryPartnerRepository.findById(d2.getId()).orElseThrow().getStatus()).isEqualTo(DeliveryPartnerStatus.BUSY);
    }

    private DeliveryPartner saveOnlineDriver(
            String email,
            String name,
            String phone,
            double lat,
            double lng,
            Instant lastLocAt,
            Instant availableSince
    ) {
        User u = saveUser(email, name, phone, User.UserRole.DRIVER);
        DeliveryPartner partner = new DeliveryPartner();
        partner.setUserId(u.getId());
        partner.setVehicleType("BIKE");
        partner.setLicenseNumber("LIC-" + phone);
        partner.setStatus(DeliveryPartnerStatus.ONLINE);
        partner.updateLocation(lat, lng, lastLocAt);
        partner.setAvailableSince(availableSince);
        return deliveryPartnerRepository.save(partner);
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("hashed");
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private Order saveOrder(OrderStatus status, Instant readyAt) {
        Order o = new Order();
        o.setCustomerUserId(customerId);
        o.setRestaurantId(restaurantId);
        o.setStatus(status);
        o.setTotalAmountInCents(25000L);
        o.setDeliveryAddress("50 Delivery Way");
        o.setPaidAt(Instant.now().minusSeconds(300));
        o.setPreparingAt(Instant.now().minusSeconds(100));
        o.setReadyAt(readyAt);
        return orderRepository.save(o);
    }
}
