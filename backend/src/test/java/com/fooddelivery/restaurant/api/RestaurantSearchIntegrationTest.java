package com.fooddelivery.restaurant.api;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class RestaurantSearchIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanAll();

        // Near restaurant (0m from 18.5204, 73.8567)
        saveRestaurant("Pune Spice % House", "pune-spice", "Maharashtrian",
                18.520400, 73.856700, RestaurantStatus.ACTIVE, false, null);
        // Farther active restaurant (~1.8km away)
        saveRestaurant("Deccan Pasta", "deccan-pasta", "Italian",
                18.536000, 73.856700, RestaurantStatus.ACTIVE, false, null);
        // Hidden: PENDING, SUSPENDED, paused, deleted
        saveRestaurant("Hidden Pending", "hidden-pend", "Italian",
                18.520400, 73.856700, RestaurantStatus.PENDING_APPROVAL, false, null);
        saveRestaurant("Hidden Suspended", "hidden-susp", "Italian",
                18.520400, 73.856700, RestaurantStatus.SUSPENDED, false, null);
        saveRestaurant("Hidden Paused", "hidden-pause", "Italian",
                18.520400, 73.856700, RestaurantStatus.ACTIVE, true, null);
        saveRestaurant("Hidden Deleted", "hidden-del", "Italian",
                18.520400, 73.856700, RestaurantStatus.ACTIVE, false, Instant.now());
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        jdbcTemplate.update("DELETE FROM admin_audit_logs");
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        jdbcTemplate.update("DELETE FROM menu_categories");
        jdbcTemplate.update("DELETE FROM restaurant_opening_hours");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();
    }

    @Test
    void search_filtersByQueryAndCuisineAndGlobalFallback() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Deccan Pasta"))
                .andExpect(jsonPath("$[0].distanceMeters").value(nullValue()))
                .andExpect(jsonPath("$[1].name").value("Pune Spice % House"));

        mockMvc.perform(get("/api/v1/restaurants?cuisine=italian"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Deccan Pasta"));

        mockMvc.perform(get("/api/v1/restaurants").param("q", "Deccan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Deccan Pasta"));
    }

    @Test
    void search_escapesWildcardsAndRejectsShortQuery() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants").param("q", "%"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/restaurants").param("q", "e %"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Pune Spice % House"));

        mockMvc.perform(get("/api/v1/restaurants").param("q", "%_nope"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void search_injectionStringRemainsInert() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants").param("q", "' OR 1=1 --"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void search_hidesPendingSuspendedPausedAndDeletedRestaurants() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants").param("q", "Hidden"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/v1/restaurants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void search_ordersNearbyRestaurantsByDistanceAndRejectsSingleCoordinate() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants?lat=18.5204&lng=73.8567&radiusMeters=10000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Pune Spice % House"))
                .andExpect(jsonPath("$[0].cuisine").value("Maharashtrian"))
                .andExpect(jsonPath("$[0].distanceMeters").value(0.0))
                .andExpect(jsonPath("$[1].name").value("Deccan Pasta"))
                .andExpect(jsonPath("$[1].distanceMeters").value(greaterThan(1000.0)));

        mockMvc.perform(get("/api/v1/restaurants?lat=18.5204"))
                .andExpect(status().isBadRequest());
    }

    private Restaurant saveRestaurant(
            String name, String slug, String cuisine, double lat, double lng,
            RestaurantStatus status, boolean paused, Instant deletedAt
    ) {
        User owner = new User();
        owner.setEmail("srch-" + slug + "@test.com");
        owner.setFullName("Owner " + slug);
        owner.setPhone(null);
        owner.setPasswordHash("hashed");
        owner.setRole(User.UserRole.RESTAURANT_OWNER);
        owner.setStatus(UserStatus.ACTIVE);
        UUID ownerId = userRepository.save(owner).getId();

        Restaurant r = new Restaurant();
        r.setOwnerUserId(ownerId);
        r.setName(name);
        r.setSlug(slug);
        r.setCuisine(cuisine);
        r.setPhone("9100000099");
        r.setAddressLine("10 Test Rd");
        r.updateCoordinates(BigDecimal.valueOf(lat), BigDecimal.valueOf(lng));
        r.setStatus(status);
        r.setPaused(paused);
        r.setDeletedAt(deletedAt);
        return restaurantRepository.save(r);
    }
}
