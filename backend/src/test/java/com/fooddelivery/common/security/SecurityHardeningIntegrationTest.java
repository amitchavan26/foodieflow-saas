package com.fooddelivery.common.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;

@SpringBootTest(properties = {
        "app.cookie.secure=true",
        "app.orders.max-total-cents=50000"
})
@AutoConfigureMockMvc
class SecurityHardeningIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private PaymentGateway paymentGateway;

    private UUID restaurantId;
    private UUID menuItemId;
    private UUID customerOrderId;
    private String customerToken;
    private String ownerToken;
    private String suspendedToken;
    private String customerEmail;
    private String suspendedEmail;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        User owner = new User();
        owner.setEmail("sec-owner@test.com");
        owner.setPasswordHash(passwordEncoder.encode("SecretPass123!"));
        owner.setFullName("Sec Owner");
        owner.setPhone("8000000001");
        owner.setRole(User.UserRole.RESTAURANT_OWNER);
        owner.setStatus(UserStatus.ACTIVE);
        owner = userRepository.save(owner);

        customerEmail = "sec-customer@test.com";
        User customer = new User();
        customer.setEmail(customerEmail);
        customer.setPasswordHash(passwordEncoder.encode("SecretPass123!"));
        customer.setFullName("Sec Customer");
        customer.setPhone("8000000002");
        customer.setRole(User.UserRole.CUSTOMER);
        customer.setStatus(UserStatus.ACTIVE);
        customer = userRepository.save(customer);

        suspendedEmail = "sec-suspended@test.com";
        User suspended = new User();
        suspended.setEmail(suspendedEmail);
        suspended.setPasswordHash(passwordEncoder.encode("SecretPass123!"));
        suspended.setFullName("Sec Suspended");
        suspended.setPhone("8000000003");
        suspended.setRole(User.UserRole.CUSTOMER);
        suspended.setStatus(UserStatus.SUSPENDED);
        suspended = userRepository.save(suspended);

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Sec Rest");
        rest.setSlug("sec-rest");
        rest.setPhone("8000000004");
        rest.setAddressLine("10 Sec St");
        rest.setLatitude(BigDecimal.valueOf(12.9716));
        rest.setLongitude(BigDecimal.valueOf(77.5946));
        rest.setPrepTimeMinutes(25);
        rest.setDeliveryRadiusMeters(5000);
        rest.setStatus(RestaurantStatus.ACTIVE);
        restaurantId = restaurantRepository.save(rest).getId();

        menuItemId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                menuItemId, restaurantId, "Veg Pizza", 20000L, true);

        Order order = new Order();
        order.setCustomerUserId(customer.getId());
        order.setRestaurantId(restaurantId);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmountInCents(20000L);
        order.setDeliveryAddress("10 Customer Ave");
        order.addItem(OrderItem.snapshot(order, menuItemId, "Veg Pizza", 20000L, 1));
        customerOrderId = orderRepository.save(order).getId();

        customerToken = tokenFor(customer);
        ownerToken = tokenFor(owner);
        suspendedToken = tokenFor(suspended);

        when(paymentGateway.createOrder(any(), anyLong()))
                .thenReturn(new PaymentGateway.PspOrder("order_rzp_sec", 20000L, "INR", "rzp_test_sec"));
    }

    @Test
    void createOrder_authAndRoleMatrix_401vs403vs201() throws Exception {
        String body = orderPayload(1);

        // No token -> 401 JSON
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));

        // Garbage token -> 401 JSON
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.2")
                        .header("Authorization", "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Token signed with wrong secret -> 401 JSON
        String wrongSecretToken = Jwts.builder()
                .subject(customerEmail)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor("another-secret-key-0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.3")
                        .header("Authorization", "Bearer " + wrongSecretToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Cookie-only POST -> 401 JSON (cookies allowed on GET/HEAD only)
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.4")
                        .cookie(new Cookie("JWT", customerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Owner Bearer token -> 403 JSON (not 500)
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.5")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));

        // Valid Customer Bearer token -> 201 Created
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.0.6")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_rzp_sec"));
    }

    @Test
    void unauthenticatedRequestsToProtectedAndTrackEndpoints_return401Json() throws Exception {
        mockMvc.perform(get("/api/v1/orders/" + customerOrderId + "/track"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/orders/" + customerOrderId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/orders/my-orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void cookieOnlyGet_isAllowedForReadEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/orders/" + customerOrderId)
                        .cookie(new Cookie("JWT", customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerOrderId.toString()));
    }

    @Test
    void suspendedUser_isRejectedAtLoginAndJwtFilter() throws Exception {
        // Suspended user login -> 403 JSON (not 500)
        String loginJson = """
                {"email":"%s","password":"SecretPass123!"}
                """.formatted(suspendedEmail);
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "10.0.1.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // Suspended user existing Bearer token -> 401 JSON
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.1.2")
                        .header("Authorization", "Bearer " + suspendedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderPayload(1)))
                .andExpect(status().isUnauthorized());

        // Suspended user existing JWT cookie on GET -> 401 JSON
        mockMvc.perform(get("/api/v1/orders/" + customerOrderId)
                        .cookie(new Cookie("JWT", suspendedToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginSetsSecureCookieWhenConfiguredAndOrderCapIsEnforced() throws Exception {
        String loginJson = """
                {"email":"%s","password":"SecretPass123!"}
                """.formatted(customerEmail);
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "10.0.2.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(cookie().secure("JWT", true));

        // 3 * 20000 = 60000 > configured 50000 cap -> 400
        mockMvc.perform(post("/api/v1/restaurants/" + restaurantId + "/orders")
                        .header("X-Forwarded-For", "10.0.2.2")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderPayload(3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Order total exceeds maximum allowed amount"));
    }

    private String tokenFor(User user) {
        var details = new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPasswordHash(),
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
        return jwtService.generateToken(details);
    }

    private String orderPayload(int qty) {
        return """
                {
                  "deliveryAddress": "10 Customer Ave",
                  "items": [{"menuItemId": "%s", "quantity": %d}]
                }
                """.formatted(menuItemId, qty);
    }
}
