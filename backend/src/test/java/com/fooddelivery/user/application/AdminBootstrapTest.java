package com.fooddelivery.user.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
class AdminBootstrapTest {

    @Autowired private AdminBootstrap adminBootstrap;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanAll();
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
    void bootstrap_bothBlank_createsNothing() {
        adminBootstrap.bootstrap("", "");
        adminBootstrap.bootstrap(null, null);
        assertThat(userRepository.count()).isZero();
    }

    @Test
    void bootstrap_onlyOneSetOrShortPassword_failsFast() {
        assertThatThrownBy(() -> adminBootstrap.bootstrap("admin@example.com", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("provided together");

        assertThatThrownBy(() -> adminBootstrap.bootstrap("", "StrongPass12345!"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("provided together");

        assertThatThrownBy(() -> adminBootstrap.bootstrap("admin@example.com", "short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 12");

        assertThat(userRepository.count()).isZero();
    }

    @Test
    void bootstrap_validEnv_createsAdminOnceAndNeverOverwritesExisting() {
        adminBootstrap.bootstrap("root-admin@example.com", "SuperSecret12345!");

        User created = userRepository.findByEmail("root-admin@example.com").orElseThrow();
        assertThat(created.getRole()).isEqualTo(User.UserRole.ADMIN);
        assertThat(created.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(passwordEncoder.matches("SuperSecret12345!", created.getPasswordHash())).isTrue();

        String originalHash = created.getPasswordHash();
        var originalId = created.getId();

        // Second start with different password leaves existing admin untouched
        adminBootstrap.bootstrap("root-admin@example.com", "DifferentPass999!");
        User reloaded = userRepository.findByEmail("root-admin@example.com").orElseThrow();
        assertThat(reloaded.getId()).isEqualTo(originalId);
        assertThat(reloaded.getPasswordHash()).isEqualTo(originalHash);
        assertThat(reloaded.getRole()).isEqualTo(User.UserRole.ADMIN);

        // Existing CUSTOMER user with configured email is never promoted or password-reset
        User existingCust = new User();
        existingCust.setEmail("cust@example.com");
        existingCust.setFullName("Customer");
        existingCust.setPasswordHash(passwordEncoder.encode("CustPassword123!"));
        existingCust.setRole(User.UserRole.CUSTOMER);
        existingCust.setStatus(UserStatus.ACTIVE);
        existingCust = userRepository.save(existingCust);

        adminBootstrap.bootstrap("cust@example.com", "OverridePass999!");
        User custAfter = userRepository.findById(existingCust.getId()).orElseThrow();
        assertThat(custAfter.getRole()).isEqualTo(User.UserRole.CUSTOMER);
        assertThat(passwordEncoder.matches("CustPassword123!", custAfter.getPasswordHash())).isTrue();
    }
}
