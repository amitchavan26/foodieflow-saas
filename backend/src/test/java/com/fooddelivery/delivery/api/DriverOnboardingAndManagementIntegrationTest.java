package com.fooddelivery.delivery.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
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
import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.delivery.application.DispatchService;
import com.fooddelivery.delivery.application.DriverOnboardingService;
import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.domain.DeliveryStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.application.UserAccountPort;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class DriverOnboardingAndManagementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private DriverOnboardingService driverOnboardingService;
    @Autowired private DispatchService dispatchService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private UserAccountPort userAccountPort;

    private User customerA;
    private User customerB;
    private User owner;
    private UUID restaurantId;
    private UUID menuItemId;
    private String customerAToken;
    private String customerBToken;
    private String ownerToken;

    @BeforeEach
    void setUp() {
        cleanAll();

        customerA = saveUser("drv-custA@test.com", "Alice DriverApplicant", "6000000001", User.UserRole.CUSTOMER);
        customerB = saveUser("drv-custB@test.com", "Ben SecondCustomer", "6000000002", User.UserRole.CUSTOMER);
        owner = saveUser("drv-owner@test.com", "Olivia Owner", "6000000003", User.UserRole.RESTAURANT_OWNER);

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Noodle Bar");
        rest.setSlug("noodle-bar");
        rest.setPhone("6000000099");
        rest.setAddressLine("10 Noodle St");
        rest.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        rest.setStatus(RestaurantStatus.ACTIVE);
        rest.setPaused(false);
        rest.setPrepTimeMinutes(20);
        rest.setDeliveryRadiusMeters(5000);
        restaurantId = restaurantRepository.save(rest).getId();

        menuItemId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                menuItemId, restaurantId, "Ramen Bowl", 30000L, true);

        customerAToken = tokenFor(customerA);
        customerBToken = tokenFor(customerB);
        ownerToken = tokenFor(owner);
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
    void driverEndpoints_enforce401And403AcrossRoles() throws Exception {
        UUID anyOrderId = UUID.randomUUID();
        var driverRequests = new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
                get("/api/v1/driver/profile"),
                patch("/api/v1/driver/availability").contentType(MediaType.APPLICATION_JSON).content("{\"online\":true}"),
                post("/api/v1/driver/location").contentType(MediaType.APPLICATION_JSON).content("{\"latitude\":12.97,\"longitude\":77.59}"),
                get("/api/v1/driver/orders"),
                post("/api/v1/driver/orders/" + anyOrderId + "/pickup"),
                post("/api/v1/driver/orders/" + anyOrderId + "/deliver")
        };

        for (var req : driverRequests) {
            mockMvc.perform(req).andExpect(status().isUnauthorized());
        }

        var custRequests = new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
                get("/api/v1/driver/profile"),
                patch("/api/v1/driver/availability").contentType(MediaType.APPLICATION_JSON).content("{\"online\":true}"),
                post("/api/v1/driver/location").contentType(MediaType.APPLICATION_JSON).content("{\"latitude\":12.97,\"longitude\":77.59}"),
                get("/api/v1/driver/orders"),
                post("/api/v1/driver/orders/" + anyOrderId + "/pickup"),
                post("/api/v1/driver/orders/" + anyOrderId + "/deliver")
        };
        for (var req : custRequests) {
            mockMvc.perform(req.header("Authorization", "Bearer " + customerAToken))
                    .andExpect(status().isForbidden());
        }

        // RESTAURANT_OWNER also forbidden on driver endpoints and /driver/onboard
        mockMvc.perform(get("/api/v1/driver/profile")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/driver/onboard")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"BIKE\",\"licenseNumber\":\"KA01AB1234\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void driverOnboarding_validationDoubleApplyAndAtomicApproval() throws Exception {
        // Invalid onboard -> 400
        mockMvc.perform(post("/api/v1/driver/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"\",\"licenseNumber\":\"\"}"))
                .andExpect(status().isBadRequest());

        // Apply -> 201 PENDING_APPROVAL, role stays CUSTOMER
        MvcResult applyRes = mockMvc.perform(post("/api/v1/driver/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"SCOOTER\",\"licenseNumber\":\"KA05XY9999\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();
        UUID partnerId = UUID.fromString(objectMapper.readTree(applyRes.getResponse().getContentAsString()).get("id").asText());

        // Double apply -> 409
        mockMvc.perform(post("/api/v1/driver/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"CAR\",\"licenseNumber\":\"KA05ZZ0000\"}"))
                .andExpect(status().isConflict());

        // Status endpoint returns PENDING_APPROVAL
        mockMvc.perform(get("/api/v1/driver/onboard/status")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        // If UserAccountPort fails, approveDriver rolls back cleanly
        doThrow(new RuntimeException("Simulated promotion error"))
                .when(userAccountPort).promoteToDriver(customerA.getId());
        assertThatThrownBy(() -> driverOnboardingService.approveDriver(partnerId))
                .isInstanceOf(RuntimeException.class);
        assertThat(deliveryPartnerRepository.findById(partnerId).orElseThrow().getStatus())
                .isEqualTo(DeliveryPartnerStatus.PENDING_APPROVAL);
        assertThat(userRepository.findById(customerA.getId()).orElseThrow().getRole())
                .isEqualTo(User.UserRole.CUSTOMER);

        // Clean approval promotes role atomically (existing JWT immediately sees DRIVER via DB per request!)
        doCallRealMethod().when(userAccountPort).promoteToDriver(customerA.getId());
        var approved = driverOnboardingService.approveDriver(partnerId);
        assertThat(approved.status()).isEqualTo("OFFLINE");
        assertThat(userRepository.findById(customerA.getId()).orElseThrow().getRole())
                .isEqualTo(User.UserRole.DRIVER);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DRIVER"));

        // DRIVER cannot place orders -> 403; cannot re-apply -> 403
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddress\":\"Home\",\"items\":[{\"menuItemId\":\"" + menuItemId + "\",\"quantity\":1}]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/driver/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleType\":\"BIKE\",\"licenseNumber\":\"KA01XX1111\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void availabilityLocationAndFullDeliveryLifecycle_enforcesValidationTenancyAndPrivacy() throws Exception {
        // Create & approve Driver A and Driver B directly via onboarding
        User driverUserA = saveUser("drv-a@test.com", "Sam Rider", "6000000010", User.UserRole.CUSTOMER);
        User driverUserB = saveUser("drv-b@test.com", "Tim Rider", "6000000011", User.UserRole.CUSTOMER);
        DeliveryPartner partnerA = createApprovedDriver(driverUserA, "BIKE", "KA01A1111");
        DeliveryPartner partnerB = createApprovedDriver(driverUserB, "SCOOTER", "KA01B2222");

        String driverAToken = tokenFor(userRepository.findById(driverUserA.getId()).orElseThrow());
        String driverBToken = tokenFor(userRepository.findById(driverUserB.getId()).orElseThrow());

        // Location ping while OFFLINE -> 409
        mockMvc.perform(post("/api/v1/driver/location")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.971611,\"longitude\":77.594611}"))
                .andExpect(status().isConflict());

        // Go ONLINE -> 200
        mockMvc.perform(patch("/api/v1/driver/availability")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ONLINE"));

        // Invalid coordinates -> 400
        mockMvc.perform(post("/api/v1/driver/location")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":91.0,\"longitude\":77.5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/driver/location")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.9,\"longitude\":-181.0}"))
                .andExpect(status().isBadRequest());

        // Valid location ping near restaurant (6 decimal precision stored, only latest retained)
        mockMvc.perform(post("/api/v1/driver/location")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.972123,\"longitude\":77.595123}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLocation").value(true));

        // Ready order for Customer A dispatched to Driver A
        Order order = new Order();
        order.setCustomerUserId(customerA.getId());
        order.setRestaurantId(restaurantId);
        order.setStatus(OrderStatus.READY);
        order.setTotalAmountInCents(30000L);
        order.setDeliveryAddress("77 Customer St");
        order.setPaidAt(Instant.now().minusSeconds(120));
        order.setReadyAt(Instant.now().minusSeconds(10));
        order.addItem(OrderItem.snapshot(order, menuItemId, "Ramen Bowl", 30000L, 1));
        order = orderRepository.save(order);

        assertThat(dispatchService.dispatchOrder(order.getId())).isTrue();

        // Driver A cannot go OFFLINE while BUSY -> 409
        mockMvc.perform(patch("/api/v1/driver/availability")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":false}"))
                .andExpect(status().isConflict());

        // Deliver before pickup -> 409
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/deliver")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isConflict());

        // Driver B cannot pickup or deliver Driver A's order -> 404; Driver B order list is empty
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/pickup")
                        .header("Authorization", "Bearer " + driverBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/deliver")
                        .header("Authorization", "Bearer " + driverBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/driver/orders")
                        .header("Authorization", "Bearer " + driverBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        // Driver A active orders list has minimal fields and NO phone/email
        MvcResult driverOrdersRes = mockMvc.perform(get("/api/v1/driver/orders?active=true")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].restaurantName").value("Noodle Bar"))
                .andExpect(jsonPath("$.content[0].customerFirstName").value("Alice"))
                .andExpect(jsonPath("$.content[0].deliveryStatus").value("ASSIGNED"))
                .andReturn();
        String driverOrdersBody = driverOrdersRes.getResponse().getContentAsString();
        assertThat(driverOrdersBody).doesNotContain("6000000001", "drv-custA@test.com", "6000000099");

        // Check explicit privacy keys absent on serialized JSON responses
        JsonNode driverOrdersJson = objectMapper.readTree(driverOrdersBody).get("content").get(0);
        assertThat(driverOrdersJson.has("email")).isFalse();
        assertThat(driverOrdersJson.has("phone")).isFalse();
        assertThat(driverOrdersJson.has("customerEmail")).isFalse();
        assertThat(driverOrdersJson.has("customerPhone")).isFalse();

        // Unauthenticated & unknown order on GET /delivery
        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders/" + UUID.randomUUID() + "/delivery")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isNotFound());

        // Customer A delivery info while READY/ASSIGNED -> coarse location must be NULL!
        // Customer B reading Customer A's delivery info -> 404
        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery")
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigned").value(true))
                .andExpect(jsonPath("$.driverFirstName").value("Sam"))
                .andExpect(jsonPath("$.vehicleType").value("BIKE"))
                .andExpect(jsonPath("$.deliveryStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.coarseLatitude").value(nullValue()))
                .andExpect(jsonPath("$.coarseLongitude").value(nullValue()));

        // Driver cannot access customer /delivery endpoint -> 403
        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isForbidden());

        // Pickup: READY -> OUT_FOR_DELIVERY
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/pickup")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("PICKED_UP"))
                .andExpect(jsonPath("$.orderStatus").value("OUT_FOR_DELIVERY"));

        // Repeat pickup -> 409
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/pickup")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isConflict());

        // While OUT_FOR_DELIVERY: customer delivery info includes coarse lat/lng rounded to 3 decimals & NO phone/email
        MvcResult custDeliveryRes = mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("OUT_FOR_DELIVERY"))
                .andExpect(jsonPath("$.coarseLatitude").value(12.972))
                .andExpect(jsonPath("$.coarseLongitude").value(77.595))
                .andReturn();
        String custDeliveryBody = custDeliveryRes.getResponse().getContentAsString();
        assertThat(custDeliveryBody).doesNotContain("6000000010", "drv-a@test.com", "KA01A1111");
        JsonNode custDeliveryJson = objectMapper.readTree(custDeliveryBody);
        assertThat(custDeliveryJson.has("phone")).isFalse();
        assertThat(custDeliveryJson.has("email")).isFalse();
        assertThat(custDeliveryJson.has("driverPhone")).isFalse();
        assertThat(custDeliveryJson.has("driverEmail")).isFalse();

        // Owner board shows PICKED_UP & driverFirstName
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restaurantId + "/orders")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].driverAssigned").value(true))
                .andExpect(jsonPath("$.content[0].driverFirstName").value("Sam"))
                .andExpect(jsonPath("$.content[0].deliveryStatus").value("PICKED_UP"));

        // Deliver: OUT_FOR_DELIVERY -> DELIVERED, driver returns to ONLINE
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/deliver")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.orderStatus").value("DELIVERED"));

        // Repeat deliver -> 409
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/deliver")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isConflict());

        // Driver is ONLINE again; completed order moves to active=false; customer delivery info hides coarse location
        assertThat(deliveryPartnerRepository.findById(partnerA.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryPartnerStatus.ONLINE);
        mockMvc.perform(get("/api/v1/driver/orders?active=true")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get("/api/v1/driver/orders?active=false")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/delivery")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.coarseLatitude").value(nullValue()))
                .andExpect(jsonPath("$.coarseLongitude").value(nullValue()));

        // Driver profile contains NO email/phone fields; invalid availability {online: null} -> 400
        MvcResult profRes = mockMvc.perform(get("/api/v1/driver/profile")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode profJson = objectMapper.readTree(profRes.getResponse().getContentAsString());
        assertThat(profJson.has("email")).isFalse();
        assertThat(profJson.has("phone")).isFalse();

        mockMvc.perform(patch("/api/v1/driver/availability")
                        .header("Authorization", "Bearer " + driverAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":null}"))
                .andExpect(status().isBadRequest());

        // Pickup on already-DELIVERED order -> 409
        mockMvc.perform(post("/api/v1/driver/orders/" + order.getId() + "/pickup")
                        .header("Authorization", "Bearer " + driverAToken))
                .andExpect(status().isConflict());

        // Driver SUSPENDED -> 403; PENDING_APPROVAL -> 409 on availability/location
        partnerB.setStatus(DeliveryPartnerStatus.SUSPENDED);
        deliveryPartnerRepository.save(partnerB);
        mockMvc.perform(patch("/api/v1/driver/availability")
                        .header("Authorization", "Bearer " + driverBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true}"))
                .andExpect(status().isForbidden());

        partnerB.setStatus(DeliveryPartnerStatus.PENDING_APPROVAL);
        deliveryPartnerRepository.save(partnerB);
        mockMvc.perform(patch("/api/v1/driver/availability")
                        .header("Authorization", "Bearer " + driverBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/driver/location")
                        .header("Authorization", "Bearer " + driverBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.97,\"longitude\":77.59}"))
                .andExpect(status().isConflict());
    }

    private DeliveryPartner createApprovedDriver(User applicant, String vehicle, String license) throws Exception {
        var applied = driverOnboardingService.apply(applicant.getId(), new com.fooddelivery.delivery.api.dto.OnboardDriverRequest(vehicle, license));
        driverOnboardingService.approveDriver(applied.id());
        return deliveryPartnerRepository.findById(applied.id()).orElseThrow();
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private String tokenFor(User user) {
        var details = new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPasswordHash(),
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
        return jwtService.generateToken(details);
    }
}
