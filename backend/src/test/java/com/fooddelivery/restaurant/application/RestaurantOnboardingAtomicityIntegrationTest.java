package com.fooddelivery.restaurant.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuCategoryRepository;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantOpeningHourRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.application.UserAccountPort;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
class RestaurantOnboardingAtomicityIntegrationTest {

    @Autowired private RestaurantOnboardingService onboardingService;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuCategoryRepository menuCategoryRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private RestaurantOpeningHourRepository openingHourRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private UserAccountPort userAccountPort;

    private UUID applicantId;
    private UUID pendingRestId;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        openingHourRepository.deleteAll();
        menuItemRepository.deleteAll();
        menuCategoryRepository.deleteAll();
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        User applicant = new User();
        applicant.setEmail("atomic-applicant@test.com");
        applicant.setPasswordHash("hashed");
        applicant.setFullName("Atomic Applicant");
        applicant.setPhone("6000000001");
        applicant.setRole(User.UserRole.CUSTOMER);
        applicant.setStatus(UserStatus.ACTIVE);
        applicantId = userRepository.save(applicant).getId();

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(applicantId);
        rest.setName("Atomic Kitchen");
        rest.setSlug("atomic-kitchen");
        rest.setCuisine("Indian");
        rest.setPhone("6000000002");
        rest.setAddressLine("1 Atomic Rd");
        rest.updateCoordinates(new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        rest.setStatus(RestaurantStatus.PENDING_APPROVAL);
        rest.setPaused(false);
        rest.setPrepTimeMinutes(25);
        rest.setDeliveryRadiusMeters(5000);
        pendingRestId = restaurantRepository.save(rest).getId();
    }

    @Test
    void approveRestaurant_isAtomic_rollsBackRestaurantStatusIfRolePromotionFails() {
        doThrow(new RuntimeException("Simulated role promotion failure"))
                .when(userAccountPort).promoteToRestaurantOwner(applicantId);

        assertThatThrownBy(() -> onboardingService.approveRestaurant(pendingRestId))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated role promotion failure");

        Restaurant afterFailure = restaurantRepository.findById(pendingRestId).orElseThrow();
        User userAfterFailure = userRepository.findById(applicantId).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(RestaurantStatus.PENDING_APPROVAL);
        assertThat(userAfterFailure.getRole()).isEqualTo(User.UserRole.CUSTOMER);
    }
}
