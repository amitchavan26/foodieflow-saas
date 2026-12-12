package com.fooddelivery.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooddelivery.common.audit.AdminAuditLog;
import com.fooddelivery.common.audit.AdminAuditLogRepository;
import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.delivery.api.dto.OnboardDriverRequest;
import com.fooddelivery.delivery.application.DispatchService;
import com.fooddelivery.delivery.application.DriverOnboardingService;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.domain.DeliveryStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.domain.Refund;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.api.dto.OnboardRestaurantRequest;
import com.fooddelivery.restaurant.application.RestaurantOnboardingService;
import com.fooddelivery.restaurant.domain.MenuItem;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.application.AdminUserService;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class AdminOperationsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private RestaurantOnboardingService restaurantOnboardingService;
    @Autowired private DriverOnboardingService driverOnboardingService;
    @Autowired private DispatchService dispatchService;
    @Autowired private AdminUserService adminUserService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private PaymentGateway paymentGateway;
    @MockitoSpyBean private AdminAuditLogRepository auditLogRepository;

    private User admin1;
    private User admin2;
    private User customer;
    private String admin1Token;
    private String customerToken;

    @BeforeEach
    void setUp() {
        cleanAll();
        admin1 = saveUser("adm1@test.com", "Admin One", "5000000001", User.UserRole.ADMIN);
        admin2 = saveUser("adm2@test.com", "Admin Two", "5000000002", User.UserRole.ADMIN);
        customer = saveUser("adm-cust@test.com", "Casey Customer", "5000000003", User.UserRole.CUSTOMER);
        admin1Token = tokenFor(admin1);
        customerToken = tokenFor(customer);

        doReturn(new PaymentGateway.PspRefund("rfnd_adm_1"))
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
    void restaurantAdminLifecycle_rejectAllowsReapply_suspendBlocksPublicOrdersAndResume_auditRecorded() throws Exception {
        // Applicant applies -> PENDING_APPROVAL
        var app1 = restaurantOnboardingService.apply(customer.getId(), new OnboardRestaurantRequest(
                "Curry House", "Desc", "Indian", "5000000010", "10 Spice St",
                new BigDecimal("12.971600"), new BigDecimal("77.594600"), 25, 5000, null));

        // Validation: blank reason -> 400, >300 reason -> 400
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app1.id() + "/reject")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app1.id() + "/reject")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + "x".repeat(301) + "\"}"))
                .andExpect(status().isBadRequest());

        // Reject -> REJECTED + applicant sees reason in /onboard/status and may apply again
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app1.id() + "/reject")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Missing FSSAI license\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Missing FSSAI license"));

        mockMvc.perform(get("/api/v1/restaurants/onboard/status")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Missing FSSAI license"));

        var app2 = restaurantOnboardingService.apply(customer.getId(), new OnboardRestaurantRequest(
                "Curry House v2", "Desc", "Indian", "5000000010", "10 Spice St",
                new BigDecimal("12.971600"), new BigDecimal("77.594600"), 25, 5000, null));

        // Search with wildcard escaping and listing validation
        mockMvc.perform(get("/api/v1/admin/restaurants?size=101")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/restaurants?sort=ownerUserId")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/restaurants?q=a")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/restaurants?q=%25_inject")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        // Approve app2 -> ACTIVE + role promoted
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app2.id() + "/approve")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(userRepository.findById(customer.getId()).orElseThrow().getRole())
                .isEqualTo(User.UserRole.RESTAURANT_OWNER);

        // Repeat approve -> 409; unknown id -> 404
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app2.id() + "/approve")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/restaurants/" + UUID.randomUUID() + "/approve")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isNotFound());

        // Add item and customer buyer for order test
        UUID itemId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                itemId, app2.id(), "Curry", 30000L, true);
        User buyer = saveUser("buyer@test.com", "Buyer", "5000000019", User.UserRole.CUSTOMER);
        String buyerToken = tokenFor(buyer);

        // Suspend restaurant -> hidden from public search, cannot order, owner cannot resume!
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app2.id() + "/suspend")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Hygiene inspection\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/restaurants/" + app2.id())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/restaurants?lat=12.9716&lng=77.5946&radiusMeters=5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(post("/api/v1/restaurants/" + app2.id() + "/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddress\":\"1 Rd\",\"items\":[{\"menuItemId\":\"" + itemId + "\",\"quantity\":1}]}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + app2.id() + "/resume")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isConflict());

        // Reinstate -> ACTIVE again
        mockMvc.perform(post("/api/v1/admin/restaurants/" + app2.id() + "/reinstate")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Verify audit logs created ONLY for mutations (reject, approve, suspend, reinstate = 4 rows),
        // and restaurant response leaks no passwordHash/phone
        MvcResult restList = mockMvc.perform(get("/api/v1/admin/restaurants")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(restList.getResponse().getContentAsString()).doesNotContain("passwordHash", "\"phone\"", "5000000010");

        mockMvc.perform(get("/api/v1/admin/audit-logs?targetType=RESTAURANT")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(4));
    }

    @Test
    void userAdmin_enforcesSelfAndAdminProtections_privacy_andImmediateJwtRejection() throws Exception {
        // List users -> no passwordHash or phone in serialized JSON!
        MvcResult listRes = mockMvc.perform(get("/api/v1/admin/users?q=casey")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
        JsonNode userJson = objectMapper.readTree(listRes.getResponse().getContentAsString()).get("content").get(0);
        assertThat(userJson.has("passwordHash")).isFalse();
        assertThat(userJson.has("phone")).isFalse();

        // Users listing: size cap > 100, bad sort, and LIKE wildcard escaping
        mockMvc.perform(get("/api/v1/admin/users?size=101").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/users?sort=passwordHash").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/users?q=%25_nope").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        // Admin cannot suspend self, activate self, or suspend/activate another admin or last active admin -> 409
        mockMvc.perform(post("/api/v1/admin/users/" + admin1.getId() + "/suspend")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/users/" + admin1.getId() + "/activate")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/users/" + admin2.getId() + "/suspend")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isConflict());
        admin2.setStatus(UserStatus.SUSPENDED);
        userRepository.save(admin2);
        mockMvc.perform(post("/api/v1/admin/users/" + admin2.getId() + "/activate")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isConflict());
        // Last active admin protection when a non-self actor attempts to suspend/activate the sole active admin
        assertThatThrownBy(() -> adminUserService.suspendUser(admin1.getId(), admin2.getId(), "Last admin"))
                .hasMessageContaining("last active admin");
        assertThatThrownBy(() -> adminUserService.activateUser(admin1.getId(), admin2.getId(), "Last admin"))
                .hasMessageContaining("last active admin");

        // Suspend customer -> existing JWT rejected 401 and login rejected 403 -> activate restores!
        mockMvc.perform(post("/api/v1/admin/users/" + customer.getId() + "/suspend")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Fraud\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "10.9.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"adm-cust@test.com\",\"password\":\"Password123!\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/users/" + customer.getId() + "/activate")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());
    }

    @Test
    void driverAndOrderAdmin_suspendBusyDriverWarns_releaseRedispatches_forceCancelRefunds_metricsAndRollback() throws Exception {
        // Setup active restaurant + 2 drivers (d1 closer, d2 farther)
        User owner = saveUser("ord-owner@test.com", "O", "5000000020", User.UserRole.RESTAURANT_OWNER);
        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Admin Bistro");
        rest.setSlug("admin-bistro");
        rest.setPhone("5000000029");
        rest.setAddressLine("1 Admin Way");
        rest.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        rest.setStatus(RestaurantStatus.ACTIVE);
        rest = restaurantRepository.save(rest);
        MenuItem menuItem = menuItemRepository.save(new MenuItem(
                rest.getId(),
                null,
                "Dish",
                "Test dish",
                40000L,
                true
        ));

        User d1User = saveUser("adm-d1@test.com", "Driver One", "5000000021", User.UserRole.CUSTOMER);
        User d2User = saveUser("adm-d2@test.com", "Driver Two", "5000000022", User.UserRole.CUSTOMER);
        var dp1 = driverOnboardingService.apply(d1User.getId(), new OnboardDriverRequest("BIKE", "KA11"));
        var dp2 = driverOnboardingService.apply(d2User.getId(), new OnboardDriverRequest("CAR", "KA22"));
        mockMvc.perform(post("/api/v1/admin/drivers/" + dp1.id() + "/approve")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFLINE"));
        mockMvc.perform(post("/api/v1/admin/drivers/" + dp2.id() + "/approve")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk());

        // Verify driver list hides email/phone
        MvcResult drvList = mockMvc.perform(get("/api/v1/admin/drivers")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk()).andReturn();
        assertThat(drvList.getResponse().getContentAsString()).doesNotContain("adm-d1@test.com", "5000000021", "passwordHash", "\"phone\"");
        mockMvc.perform(get("/api/v1/admin/drivers?size=101").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/drivers?sort=licenseNumber").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());

        // Make d1 ONLINE at restaurant, d2 OFFLINE initially
        var d1Ent = deliveryPartnerRepository.findById(dp1.id()).orElseThrow();
        d1Ent.setStatus(DeliveryPartnerStatus.ONLINE);
        d1Ent.updateLocation(12.9716, 77.5946, Instant.now());
        d1Ent.setAvailableSince(Instant.now().minusSeconds(60));
        deliveryPartnerRepository.save(d1Ent);

        var d2Ent = deliveryPartnerRepository.findById(dp2.id()).orElseThrow();
        d2Ent.setStatus(DeliveryPartnerStatus.ONLINE);
        d2Ent.updateLocation(12.9800, 77.5946, Instant.now());
        d2Ent.setAvailableSince(Instant.now().minusSeconds(60));
        deliveryPartnerRepository.save(d2Ent);

        // Order 1 (READY) -> assigned to d1 (nearest)
        Order o1 = saveOrder(customer.getId(), rest.getId(), menuItem.getId(), OrderStatus.READY, 40000L, Instant.now().minusSeconds(120), "pay_1");
        assertThat(dispatchService.dispatchOrder(o1.getId())).isTrue();

        // Release driver on Order 1 while Order 2 does not steal d2 -> d1 goes ONLINE and gets released; release again without driver -> 409!
        // Make d2 temporarily OFFLINE during release so we verify d1 goes ONLINE cleanly, OR keep d2 ONLINE so Order 1 re-dispatches to d2 or d1!
        mockMvc.perform(post("/api/v1/admin/orders/" + o1.getId() + "/release-driver")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Driver flat tire\"}"))
                .andExpect(status().isOk());

        // Order 1 re-dispatched immediately AFTER_COMMIT to available driver
        Order o1AfterRelease = orderRepository.findById(o1.getId()).orElseThrow();
        assertThat(o1AfterRelease.getDeliveryPartnerId()).isNotNull();

        // Suspend busy driver -> status=SUSPENDED AND response warns that order was not auto-changed
        UUID activeDriverId = deliveryPartnerRepository.findByUserId(o1AfterRelease.getDeliveryPartnerId()).orElseThrow().getId();
        mockMvc.perform(post("/api/v1/admin/drivers/" + activeDriverId + "/suspend")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Safety hold\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.hasActiveDelivery").value(true))
                .andExpect(jsonPath("$.warning").isNotEmpty());
        // Order 1 stays READY untouched!
        assertThat(orderRepository.findById(o1.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.READY);

        // Reinstate driver -> OFFLINE
        mockMvc.perform(post("/api/v1/admin/drivers/" + activeDriverId + "/reinstate")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFLINE"));

        // Force-cancel Order 1 -> CANCELLED, Refund PROCESSED, Delivery CANCELLED!
        mockMvc.perform(post("/api/v1/admin/orders/" + o1.getId() + "/force-cancel")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Merchant emergency\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        Refund rfnd = refundRepository.findByOrderId(o1.getId()).orElseThrow();
        assertThat(rfnd.getStatus()).isEqualTo(RefundStatus.PROCESSED);
        assertThat(rfnd.getAmountInCents()).isEqualTo(40000L);
        assertThat(deliveryRepository.findByOrderId(o1.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryStatus.CANCELLED);

        // Force-cancel again -> 409; release-driver on CANCELLED -> 409; order list/detail hides phone/email
        mockMvc.perform(post("/api/v1/admin/orders/" + o1.getId() + "/force-cancel")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Dup\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/orders/" + o1.getId() + "/release-driver")
                        .header("Authorization", "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"No\"}"))
                .andExpect(status().isConflict());

        MvcResult ordList = mockMvc.perform(get("/api/v1/admin/orders")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk()).andReturn();
        assertThat(ordList.getResponse().getContentAsString()).doesNotContain("adm-cust@test.com", "5000000003", "passwordHash", "\"phone\"");
        mockMvc.perform(get("/api/v1/admin/orders?size=101").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/orders?sort=pspPaymentId").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/audit-logs?size=101").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/audit-logs?sort=reason").header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/orders/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isNotFound());

        // Hand-computed metrics check: add a PAID non-cancelled order (25000), PENDING_PAYMENT (10000), and a FAILED refund (25000) that must NOT count toward refundedTotalInCents
        Order o2 = saveOrder(customer.getId(), rest.getId(), menuItem.getId(), OrderStatus.PAID, 25000L, Instant.now(), "pay_2");
        saveOrder(customer.getId(), rest.getId(), menuItem.getId(), OrderStatus.PENDING_PAYMENT, 10000L, null, null);
        Refund failedRefund = new Refund();
        failedRefund.setOrderId(o2.getId());
        failedRefund.setAmountInCents(25000L);
        failedRefund.setStatus(RefundStatus.FAILED);
        failedRefund.setReason("Simulated failure");
        failedRefund.setAttempts(1);
        refundRepository.save(failedRefund);

        mockMvc.perform(get("/api/v1/admin/metrics")
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmvInCents").value(25000))
                .andExpect(jsonPath("$.refundedTotalInCents").value(40000))
                .andExpect(jsonPath("$.activeRestaurants").value(1))
                .andExpect(jsonPath("$.ordersByStatus.PAID").value(1))
                .andExpect(jsonPath("$.ordersByStatus.CANCELLED").value(1))
                .andExpect(jsonPath("$.ordersByStatus.PENDING_PAYMENT").value(1))
                .andExpect(jsonPath("$.usersByRole.ADMIN").value(2));

        // Metrics bad ranges -> 400
        Instant now = Instant.now();
        mockMvc.perform(get("/api/v1/admin/metrics")
                        .param("from", now.toString())
                        .param("to", now.minus(1, ChronoUnit.DAYS).toString())
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/metrics")
                        .param("from", now.minus(400, ChronoUnit.DAYS).toString())
                        .param("to", now.toString())
                        .header("Authorization", "Bearer " + admin1Token))
                .andExpect(status().isBadRequest());

        // Audit rollback test: if audit insert fails, user suspend rolls back completely!
        long auditCountBefore = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admin_audit_logs", Long.class);
        doThrow(new RuntimeException("Simulated audit insert failure"))
                .when(auditLogRepository).save(any());
        try {
            assertThatThrownBy(() -> adminUserService.suspendUser(customer.getId(), admin1.getId(), "Rollback check"))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            reset(auditLogRepository);
        }
        assertThat(userRepository.findById(customer.getId()).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
        long auditCountAfter = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admin_audit_logs", Long.class);
        assertThat(auditCountAfter).isEqualTo(auditCountBefore);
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

    private Order saveOrder(UUID custId, UUID restId, UUID menuItemId, OrderStatus status, long amount, Instant paidAt, String pspPaymentId) {
        Order o = new Order();
        o.setCustomerUserId(custId);
        o.setRestaurantId(restId);
        o.setStatus(status);
        o.setTotalAmountInCents(amount);
        o.setDeliveryAddress("100 Test St");
        o.setPaidAt(paidAt);
        o.setPspPaymentId(pspPaymentId);
        o.setReadyAt(status == OrderStatus.READY ? Instant.now() : null);
        o.addItem(OrderItem.snapshot(o, menuItemId, "Dish", amount, 1));
        return orderRepository.save(o);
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
