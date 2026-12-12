package com.fooddelivery.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderDriverReleasedEvent;
import com.fooddelivery.common.event.OrderPaidEvent;
import com.fooddelivery.common.event.OrderRejectedEvent;
import com.fooddelivery.common.event.RefundFailedEvent;
import com.fooddelivery.common.event.RefundProcessedEvent;
import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.delivery.api.dto.OnboardDriverRequest;
import com.fooddelivery.delivery.application.AdminDriverService;
import com.fooddelivery.delivery.application.DriverOnboardingService;
import com.fooddelivery.delivery.application.DriverService;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.notification.application.EmailSender;
import com.fooddelivery.notification.application.NotificationOutboxProcessor;
import com.fooddelivery.notification.application.NotificationOutboxService;
import com.fooddelivery.notification.application.NotificationProperties;
import com.fooddelivery.notification.application.NotificationRetentionService;
import com.fooddelivery.notification.application.SmsSender;
import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutbox;
import com.fooddelivery.notification.domain.NotificationOutboxStatus;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;
import com.fooddelivery.order.application.OrderPaymentService;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.api.dto.OnboardRestaurantRequest;
import com.fooddelivery.restaurant.application.AdminRestaurantService;
import com.fooddelivery.restaurant.application.RestaurantOnboardingService;
import com.fooddelivery.restaurant.application.RestaurantOwnerQuery;
import com.fooddelivery.restaurant.domain.MenuItem;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.application.AdminUserService;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private NotificationOutboxRepository outboxRepository;
    @Autowired private OrderService orderService;
    @Autowired private OrderPaymentService orderPaymentService;
    @Autowired private DriverService driverService;
    @Autowired private DriverOnboardingService driverOnboardingService;
    @Autowired private AdminDriverService adminDriverService;
    @Autowired private RestaurantOnboardingService restaurantOnboardingService;
    @Autowired private AdminRestaurantService adminRestaurantService;
    @Autowired private AdminUserService adminUserService;
    @Autowired private NotificationOutboxProcessor outboxProcessor;
    @Autowired private NotificationProperties notificationProperties;
    @Autowired private NotificationRetentionService retentionService;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private EmailSender emailSender;
    @MockitoSpyBean private SmsSender smsSender;
    @MockitoSpyBean private NotificationOutboxService outboxService;
    @MockitoSpyBean private RestaurantOwnerQuery restaurantOwnerQuery;

    private User admin;
    private User owner;
    private User customerA;
    private User customerB;
    private User driverUser;
    private Restaurant restaurant;
    private MenuItem menuItem;
    private String customerAToken;
    private String customerBToken;
    private String ownerToken;

    @BeforeEach
    void setUp() {
        cleanAll();
        admin = saveUser("notif-adm@test.com", "Admin User", "8000000001", User.UserRole.ADMIN);
        owner = saveUser("notif-own@test.com", "Owner Chef", "8000000002", User.UserRole.RESTAURANT_OWNER);
        customerA = saveUser("notif-ca@test.com", "Alice Buyer", "8000000003", User.UserRole.CUSTOMER);
        customerB = saveUser("notif-cb@test.com", "Bob Bystander", "8000000004", User.UserRole.CUSTOMER);
        driverUser = saveUser("notif-drv@test.com", "Vikram Rider", "8000000005", User.UserRole.DRIVER);

        restaurant = new Restaurant();
        restaurant.setOwnerUserId(owner.getId());
        restaurant.setName("Saffron Kitchen");
        restaurant.setSlug("saffron-kitchen");
        restaurant.setPhone("8000000099");
        restaurant.setAddressLine("100 Market St");
        restaurant.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant = restaurantRepository.save(restaurant);

        menuItem = menuItemRepository.save(new MenuItem(restaurant.getId(), null, "Paneer Tikka", "Hot", 25000L, true));

        var dp = new com.fooddelivery.delivery.domain.DeliveryPartner();
        dp.setUserId(driverUser.getId());
        dp.setVehicleType("BIKE");
        dp.setLicenseNumber("KA01NOTIF");
        dp.setStatus(DeliveryPartnerStatus.ONLINE);
        dp.updateLocation(12.9716, 77.5946, Instant.now());
        dp.setAvailableSince(Instant.now().minusSeconds(60));
        deliveryPartnerRepository.save(dp);

        customerAToken = tokenFor(customerA);
        customerBToken = tokenFor(customerB);
        ownerToken = tokenFor(owner);
    }

    @AfterEach
    void tearDown() {
        reset(emailSender, smsSender, outboxService, restaurantOwnerQuery);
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
    void fullOrderLifecycle_createsExactNotificationsPerRecipient_withIdempotencyAndPrivacy() throws Exception {
        Order order = createPendingOrder(customerA.getId(), 25000L);
        orderPaymentService.markPaid(order.getId(), "rzp_ord_n1", "pay_n1", 25000L, "INR");

        // Owner transitions: accept -> preparing -> ready (auto-dispatches driver)
        String ownerBase = "/api/v1/owner/restaurants/" + restaurant.getId() + "/orders/" + order.getId();
        mockMvc.perform(post(ownerBase + "/accept").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post(ownerBase + "/preparing").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post(ownerBase + "/ready").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());

        // Driver transitions: pickup -> deliver
        driverService.pickupOrder(driverUser.getId(), order.getId());
        driverService.deliverOrder(driverUser.getId(), order.getId());

        List<NotificationOutbox> custInApp = outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(customerA.getId()))
                .toList();
        assertThat(custInApp).extracting(NotificationOutbox::getType).containsExactlyInAnyOrder(
                "ORDER_PAID", "ORDER_ACCEPTED", "ORDER_PREPARING", "ORDER_READY",
                "DRIVER_ASSIGNED", "ORDER_PICKED_UP", "ORDER_DELIVERED");

        List<NotificationOutbox> ownerInApp = outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(owner.getId()))
                .toList();
        assertThat(ownerInApp).extracting(NotificationOutbox::getType).containsExactlyInAnyOrder(
                "OWNER_NEW_ORDER", "OWNER_DRIVER_ASSIGNED", "OWNER_ORDER_PICKED_UP");

        List<NotificationOutbox> driverInApp = outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(driverUser.getId()))
                .toList();
        assertThat(driverInApp).extracting(NotificationOutbox::getType).containsExactly("DRIVER_JOB_ASSIGNED");

        assertThat(outboxRepository.countByRecipientUserIdAndChannelAndReadAtIsNull(
                customerB.getId(), NotificationChannel.IN_APP)).isZero();

        // Idempotency: re-delivering identical OrderPaidEvent produces zero extra rows!
        int beforeReplay = outboxRepository.findAll().size();
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
                eventPublisher.publishEvent(new OrderPaidEvent(
                        order.getId(), restaurant.getId(), customerA.getId(), 25000L, Instant.now())));
        assertThat(outboxRepository.findAll()).hasSize(beforeReplay);

        // Email outbox rows only created for ORDER_PAID and ORDER_DELIVERED (SMS off by default)
        List<NotificationOutbox> emailRows = outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.EMAIL)
                .toList();
        assertThat(emailRows).extracting(NotificationOutbox::getType)
                .containsExactlyInAnyOrder("ORDER_PAID", "ORDER_DELIVERED");
        assertThat(outboxRepository.findAll().stream().filter(n -> n.getChannel() == NotificationChannel.SMS)).isEmpty();

        assertThat(outboxProcessor.processDueOutbox()).isEqualTo(2);
        verify(emailSender, times(2)).send(any(), anyString(), anyString(), anyString(), anyString());
        assertThat(outboxRepository.findAll().stream().filter(n -> n.getChannel() == NotificationChannel.EMAIL))
                .allMatch(n -> n.getStatus() == NotificationOutboxStatus.SENT && n.getSentAt() != null);

        // Serialized JSON leaks NO email, phone, recipientUserId, or full street address
        MvcResult listRes = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(7))
                .andReturn();
        String body = listRes.getResponse().getContentAsString();
        assertThat(body).doesNotContain(
                "notif-ca@test.com", "8000000003", "recipientUserId", "\"email\"", "\"phone\"", "100 Market St");
    }

    @Test
    void rejectionCancelAdminRefundAndOnboardingEvents_notifyCorrectRecipients() {
        Order ord = createPendingOrder(customerA.getId(), 15000L);
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            eventPublisher.publishEvent(new OrderRejectedEvent(
                    ord.getId(), restaurant.getId(), customerA.getId(), 15000L, "pay_r", "Out of paneer", Instant.now()));
            eventPublisher.publishEvent(new OrderCancelledEvent(
                    ord.getId(), restaurant.getId(), customerA.getId(), true, 15000L, "pay_r",
                    "Changed mind", Instant.now(), true, driverUser.getId()));
            eventPublisher.publishEvent(new OrderDriverReleasedEvent(ord.getId(), driverUser.getId(), Instant.now()));
            eventPublisher.publishEvent(new RefundProcessedEvent(ord.getId(), customerA.getId(), 15000L, Instant.now()));
            eventPublisher.publishEvent(new RefundFailedEvent(ord.getId(), customerA.getId(), 15000L, "Gateway timeout", Instant.now()));
        });

        List<NotificationOutbox> custTypes = outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(customerA.getId()))
                .toList();
        assertThat(custTypes).extracting(NotificationOutbox::getType).containsExactlyInAnyOrder(
                "ORDER_REJECTED", "ORDER_CANCELLED", "REFUND_PROCESSED", "REFUND_FAILED");
        assertThat(custTypes).anyMatch(n -> n.getType().equals("ORDER_REJECTED") && n.getBody().contains("Out of paneer"));

        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(owner.getId()))
                .map(NotificationOutbox::getType)).contains("OWNER_ORDER_CANCELLED");

        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getChannel() == NotificationChannel.IN_APP && n.getRecipientUserId().equals(driverUser.getId()))
                .map(NotificationOutbox::getType)).contains("DRIVER_ORDER_CANCELLED", "DRIVER_ORDER_RELEASED");

        // Onboarding & Admin suspend events
        var restApp = restaurantOnboardingService.apply(customerB.getId(), new OnboardRestaurantRequest(
                "Rejectable Cafe", "Desc", "Cafe", "8000000010", "1 Rd",
                new BigDecimal("12.97"), new BigDecimal("77.59"), 20, 4000, null));
        adminRestaurantService.reject(restApp.id(), admin.getId(), "Incomplete menu");
        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerB.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .map(NotificationOutbox::getType)).containsExactly("RESTAURANT_REJECTED");

        var drvApp = driverOnboardingService.apply(customerB.getId(), new OnboardDriverRequest("SCOOTER", "KA99Z"));
        driverOnboardingService.approveDriver(drvApp.id());
        adminUserService.suspendUser(customerA.getId(), admin.getId(), "Abuse");

        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerB.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .map(NotificationOutbox::getType)).contains("DRIVER_APPROVED");
        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerA.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .map(NotificationOutbox::getType)).contains("USER_SUSPENDED");
    }

    @Test
    void apiEndpoints_enforceAuthCookieRuleTenancyAndSizeCap() throws Exception {
        outboxService.enqueue("TEST_EVT_1", customerA.getId(), "ORDER_PAID", "Paid A", "Body A");
        outboxService.enqueue("TEST_EVT_2", customerB.getId(), "ORDER_PAID", "Paid B", "Body B");
        UUID aNotifId = outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerA.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .findFirst().orElseThrow().getId();

        // 401 without token
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/" + aNotifId + "/read")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());

        // Cookie-only POST -> 401; cookie GET -> 200
        Cookie authCookie = new Cookie("JWT", customerAToken);
        mockMvc.perform(get("/api/v1/notifications").cookie(authCookie)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/notifications/" + aNotifId + "/read").cookie(authCookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/read-all").cookie(authCookie))
                .andExpect(status().isUnauthorized());

        // Tenancy: User B reading/marking User A's notification -> 404; B list only sees B's
        mockMvc.perform(post("/api/v1/notifications/" + aNotifId + "/read")
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Paid B"));

        // Size cap (1..50)
        mockMvc.perform(get("/api/v1/notifications?size=51").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isBadRequest());

        // Unread count, unreadOnly, mark read, repeat mark read, read-all
        mockMvc.perform(get("/api/v1/notifications/unread-count").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        mockMvc.perform(post("/api/v1/notifications/" + aNotifId + "/read")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(post("/api/v1/notifications/" + aNotifId + "/read")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/v1/notifications?unreadOnly=true").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());

        outboxService.enqueue("TEST_EVT_3", customerA.getId(), "ORDER_READY", "Ready A", "Body Ready");
        mockMvc.perform(post("/api/v1/notifications/read-all").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.updated").value(1));
        mockMvc.perform(get("/api/v1/notifications/unread-count").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void listenerFailureAndBusinessRollback_behaviorAndExternalRetriesAndPurge() throws Exception {
        // 1. Listener/port exception must NEVER fail HTTP 2xx or break the business action
        Order order = createPendingOrder(customerA.getId(), 20000L);
        orderPaymentService.markPaid(order.getId(), "rzp_ord_n2", "pay_n2", 20000L, "INR");

        doThrow(new RuntimeException("Simulated notification lookup failure"))
                .when(restaurantOwnerQuery).findRestaurantOwner(any());
        doThrow(new RuntimeException("Simulated notification DB failure"))
                .when(outboxService).enqueue(any(), any(), any(), any(), any());

        mockMvc.perform(post("/api/v1/owner/restaurants/" + restaurant.getId() + "/orders/" + order.getId() + "/accept")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.ACCEPTED);

        // 2. Rolled-back transaction creates zero notifications
        doCallRealMethod().when(restaurantOwnerQuery).findRestaurantOwner(any());
        doCallRealMethod().when(outboxService).enqueue(any(), any(), any(), any(), any());
        long countBeforeRollback = outboxRepository.count();
        TransactionTemplate rollbackTx = new TransactionTemplate(transactionManager);
        rollbackTx.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new OrderPaidEvent(
                    UUID.randomUUID(), restaurant.getId(), customerA.getId(), 1000L, Instant.now()));
            status.setRollbackOnly();
        });
        assertThat(outboxRepository.count()).isEqualTo(countBeforeRollback);

        // 3. Missing email or phone -> EMAIL/SMS rows marked SKIPPED
        User noContactUser = saveUser(" ", "No Contact", null, User.UserRole.CUSTOMER);
        notificationProperties.getSms().getEnabledTypes().add("ORDER_PAID");
        try {
            outboxService.enqueue("NO_CONTACT_1", noContactUser.getId(), "ORDER_PAID", "T", "B");
        } finally {
            notificationProperties.getSms().getEnabledTypes().remove("ORDER_PAID");
        }
        List<NotificationOutbox> skippedRows = outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(noContactUser.getId())
                        && (n.getChannel() == NotificationChannel.EMAIL || n.getChannel() == NotificationChannel.SMS))
                .toList();
        assertThat(skippedRows).hasSize(2);
        assertThat(skippedRows).allMatch(r -> r.getStatus() == NotificationOutboxStatus.SKIPPED);

        // 4. Retries with exponential backoff, PII redaction in last_error, and max-attempts cap (5)
        // Clear rows from earlier scenarios (e.g. Scenario 1's ORDER_PAID EMAIL) and reset spy so counts are isolated.
        outboxRepository.deleteAll();
        reset(emailSender);

        NotificationOutbox failing = new NotificationOutbox();
        failing.setEventId("RETRY_CAP_1");
        failing.setRecipientUserId(customerA.getId());
        failing.setChannel(NotificationChannel.EMAIL);
        failing.setType("ORDER_PAID");
        failing.setTitle("Test");
        failing.setBody("Body");
        failing.setStatus(NotificationOutboxStatus.PENDING);
        failing.setAttempts(0);
        failing.setNextAttemptAt(Instant.now().minusSeconds(5));
        failing.setCreatedAt(Instant.now().minusSeconds(5));
        failing = outboxRepository.saveAndFlush(failing);

        doThrow(new IllegalStateException("SMTP fail for notif-ca@test.com phone 8000000003"))
                .when(emailSender).send(any(), anyString(), anyString(), anyString(), anyString());

        for (int i = 1; i <= 6; i++) {
            // Make row due in DB for deterministic attempt progression
            NotificationOutbox row = outboxRepository.findById(failing.getId()).orElseThrow();
            if (i > 1 && i <= 5) {
                row.setNextAttemptAt(Instant.now().minusSeconds(1));
                outboxRepository.saveAndFlush(row);
            }
            int processed = outboxProcessor.processDueOutbox();
            assertThat(processed).isEqualTo(i <= 5 ? 1 : 0);
        }
        verify(emailSender, times(5)).send(eq(failing.getId()), anyString(), anyString(), anyString(), anyString());
        verify(emailSender, times(5)).send(any(), anyString(), anyString(), anyString(), anyString());
        verifyNoMoreInteractions(emailSender);
        NotificationOutbox capped = outboxRepository.findById(failing.getId()).orElseThrow();
        assertThat(capped.getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
        assertThat(capped.getAttempts()).isEqualTo(5);
        assertThat(capped.getLastError()).contains("[redacted-email]", "[redacted-num]");
        assertThat(capped.getLastError()).doesNotContain("notif-ca@test.com", "8000000003");
        assertThat(capped.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(100));

        // 5. Retention purge (30d read IN_APP, 90d all IN_APP, 30d sent EXTERNAL)
        doNothing().when(emailSender).send(any(), anyString(), anyString(), anyString(), anyString());
        Instant baseNow = Instant.now();
        NotificationOutbox oldReadInApp = saveOutboxRow("PURGE_R_35", customerB.getId(), NotificationChannel.IN_APP,
                NotificationOutboxStatus.SENT, baseNow.minus(40, ChronoUnit.DAYS),
                baseNow.minus(35, ChronoUnit.DAYS), baseNow.minus(40, ChronoUnit.DAYS));
        NotificationOutbox oldUnread40 = saveOutboxRow("KEEP_U_40", customerB.getId(), NotificationChannel.IN_APP,
                NotificationOutboxStatus.SENT, baseNow.minus(40, ChronoUnit.DAYS),
                null, baseNow.minus(40, ChronoUnit.DAYS));
        NotificationOutbox oldUnread95 = saveOutboxRow("PURGE_U_95", customerB.getId(), NotificationChannel.IN_APP,
                NotificationOutboxStatus.SENT, baseNow.minus(95, ChronoUnit.DAYS),
                null, baseNow.minus(95, ChronoUnit.DAYS));
        NotificationOutbox oldSentEmail = saveOutboxRow("PURGE_E_35", customerB.getId(), NotificationChannel.EMAIL,
                NotificationOutboxStatus.SENT, baseNow.minus(35, ChronoUnit.DAYS),
                null, baseNow.minus(35, ChronoUnit.DAYS));

        retentionService.purgeExpiredAsOf(baseNow);

        assertThat(outboxRepository.findById(oldReadInApp.getId())).isEmpty();
        assertThat(outboxRepository.findById(oldUnread40.getId())).isPresent();
        assertThat(outboxRepository.findById(oldUnread95.getId())).isEmpty();
        assertThat(outboxRepository.findById(oldSentEmail.getId())).isEmpty();
    }

    @Test
    void retryBackoffGrowsExponentially_smsDispatchesWhenEnabled_andAdminApprovalSuspendEventsNotifyRecipients() {
        // 1. Exponential backoff: 30s -> 60s -> 120s across failed attempts
        NotificationOutbox failing = saveOutboxRow("BACKOFF_1", customerA.getId(), NotificationChannel.EMAIL,
                NotificationOutboxStatus.PENDING, Instant.now().minusSeconds(10), null, null);
        doThrow(new IllegalStateException("Transient SMTP error"))
                .when(emailSender).send(any(), anyString(), anyString(), anyString(), anyString());

        long[] prevDelaySec = new long[] { 0L };
        for (int attempt = 1; attempt <= 3; attempt++) {
            NotificationOutbox row = outboxRepository.findById(failing.getId()).orElseThrow();
            row.setNextAttemptAt(Instant.now().minusSeconds(1));
            outboxRepository.saveAndFlush(row);

            Instant beforeRun = Instant.now();
            assertThat(outboxProcessor.processDueOutbox()).isEqualTo(1);
            NotificationOutbox after = outboxRepository.findById(failing.getId()).orElseThrow();
            long delaySec = java.time.Duration.between(beforeRun, after.getNextAttemptAt()).getSeconds();
            long expectedMin = (long) (30 * Math.pow(2, attempt - 1)) - 2;
            assertThat(delaySec).isGreaterThanOrEqualTo(expectedMin);
            assertThat(delaySec).isGreaterThan(prevDelaySec[0]);
            prevDelaySec[0] = delaySec;
        }
        doNothing().when(emailSender).send(any(), anyString(), anyString(), anyString(), anyString());

        // 2. Processor skips EMAIL/SMS when recipient contact is missing at dispatch time
        User noPhone = saveUser("no-phone-proc@test.com", "No Phone", " ", User.UserRole.CUSTOMER);
        NotificationOutbox missingPhoneSms = saveOutboxRow("PROC_SKIP_SMS", noPhone.getId(), NotificationChannel.SMS,
                NotificationOutboxStatus.PENDING, Instant.now().minusSeconds(5), null, null);
        assertThat(outboxProcessor.processDueOutbox()).isEqualTo(1);
        assertThat(outboxRepository.findById(missingPhoneSms.getId()).orElseThrow().getStatus())
                .isEqualTo(NotificationOutboxStatus.SKIPPED);

        // 3. SMS channel dispatches when enabled for event type and phone is present
        notificationProperties.getSms().getEnabledTypes().add("ORDER_READY");
        try {
            outboxService.enqueue("SMS_READY_1", customerA.getId(), "ORDER_READY", "Ready", "Order ready");
        } finally {
            notificationProperties.getSms().getEnabledTypes().remove("ORDER_READY");
        }
        assertThat(outboxProcessor.processDueOutbox()).isEqualTo(1);
        verify(smsSender, times(1)).send(any(), anyString(), anyString(), anyString(), anyString());

        // 4. RestaurantApproved, RestaurantSuspended, DriverSuspended, and Admin force-cancel events
        var restApp = restaurantOnboardingService.apply(customerB.getId(), new OnboardRestaurantRequest(
                "Approved Bistro", "Desc", "Bistro", "8000000011", "2 Rd",
                new BigDecimal("18.52"), new BigDecimal("73.85"), 20, 4000, null));
        adminRestaurantService.approve(restApp.id(), admin.getId());
        adminRestaurantService.suspend(restApp.id(), admin.getId(), "Inspection");
        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerB.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .map(NotificationOutbox::getType))
                .contains("RESTAURANT_APPROVED", "RESTAURANT_SUSPENDED");

        var drvApp = driverOnboardingService.apply(customerA.getId(), new OnboardDriverRequest("BIKE", "MH12DRV"));
        driverOnboardingService.approveDriver(drvApp.id());
        adminDriverService.suspend(drvApp.id(), admin.getId(), "Policy violation");
        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerA.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .map(NotificationOutbox::getType))
                .contains("DRIVER_APPROVED", "DRIVER_SUSPENDED");

        Order adminCancelOrder = createPendingOrder(customerA.getId(), 12000L);
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
                eventPublisher.publishEvent(new OrderCancelledEvent(
                        adminCancelOrder.getId(), restaurant.getId(), customerA.getId(), true, 12000L, "pay_ac",
                        "Admin intervened", Instant.now(), false, null)));
        assertThat(outboxRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(customerA.getId()) && n.getChannel() == NotificationChannel.IN_APP)
                .anyMatch(n -> n.getType().equals("ORDER_CANCELLED") && n.getBody().contains("Admin intervened")))
                .isTrue();
    }

    private NotificationOutbox saveOutboxRow(
            String eventId,
            UUID userId,
            NotificationChannel channel,
            NotificationOutboxStatus status,
            Instant createdAt,
            Instant readAt,
            Instant sentAt
    ) {
        NotificationOutbox row = new NotificationOutbox();
        row.setEventId(eventId);
        row.setRecipientUserId(userId);
        row.setChannel(channel);
        row.setType("ORDER_PAID");
        row.setTitle("Retention Test");
        row.setBody("Body");
        row.setStatus(status);
        row.setAttempts(0);
        row.setNextAttemptAt(createdAt);
        row.setReadAt(readAt);
        row.setCreatedAt(createdAt);
        row.setSentAt(sentAt);
        return outboxRepository.saveAndFlush(row);
    }

    private Order createPendingOrder(UUID custId, long amount) {
        Order o = new Order();
        o.setCustomerUserId(custId);
        o.setRestaurantId(restaurant.getId());
        o.setStatus(OrderStatus.PENDING_PAYMENT);
        o.setTotalAmountInCents(amount);
        o.setDeliveryAddress("100 Market St");
        o.addItem(OrderItem.snapshot(o, menuItem.getId(), "Paneer Tikka", amount, 1));
        return orderRepository.save(o);
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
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
