package com.fooddelivery.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
class AdminSecurityReflectionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String customerToken;
    private String ownerToken;
    private String driverToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        cleanAll();
        customerToken = tokenFor(saveUser("refl-cust@test.com", User.UserRole.CUSTOMER));
        ownerToken = tokenFor(saveUser("refl-owner@test.com", User.UserRole.RESTAURANT_OWNER));
        driverToken = tokenFor(saveUser("refl-drv@test.com", User.UserRole.DRIVER));
        adminToken = tokenFor(saveUser("refl-admin@test.com", User.UserRole.ADMIN));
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
    void everyAdminMappedHandler_enforces401Unauthenticated_403NonAdmin_and401CookiePost() throws Exception {
        int checkedEndpoints = 0;

        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            Set<String> patterns = entry.getKey().getPatternValues();
            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/v1/admin")) {
                    continue;
                }
                Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
                for (RequestMethod method : methods) {
                    checkedEndpoints++;
                    String resolvedPath = pattern.replaceAll("\\{[^/]+\\}", UUID.randomUUID().toString());

                    // 1. Unauthenticated -> 401
                    mockMvc.perform(buildRequest(method, resolvedPath))
                            .andExpect(status().isUnauthorized());

                    // 2. CUSTOMER, RESTAURANT_OWNER, DRIVER -> 403
                    for (String tok : new String[] {customerToken, ownerToken, driverToken}) {
                        mockMvc.perform(buildRequest(method, resolvedPath)
                                        .header("Authorization", "Bearer " + tok))
                                .andExpect(status().isForbidden());
                    }

                    // 3. Mutating cookie-only POST -> 401 even with ADMIN cookie
                    if (method != RequestMethod.GET && method != RequestMethod.HEAD) {
                        mockMvc.perform(buildRequest(method, resolvedPath)
                                        .cookie(new Cookie("JWT", adminToken)))
                                .andExpect(status().isUnauthorized());
                    }
                }
            }
        }

        // Guard against misconfigured path prefix matching 0 endpoints
        assertThat(checkedEndpoints).isGreaterThanOrEqualTo(17);
    }

    private static MockHttpServletRequestBuilder buildRequest(RequestMethod method, String path) {
        HttpMethod httpMethod = HttpMethod.valueOf(method.name());
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(httpMethod, path);
        if (httpMethod == HttpMethod.POST || httpMethod == HttpMethod.PATCH || httpMethod == HttpMethod.PUT) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"check\"}");
        }
        return builder;
    }

    private User saveUser(String email, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName("Refl " + role.name());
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
