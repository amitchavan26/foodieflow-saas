package com.fooddelivery.common.config;

import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Slf4j
@Component
@Profile("dev & !prod")
@RequiredArgsConstructor
public class DevDataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), 4326);

    @Override
    @Transactional
    public void run(String... args) {
        log.info("Seeding development test data...");

        // 1. Create owner user
        User owner = userRepository.findByEmail("owner@test.com").orElseGet(() -> {
            User u = new User();
            u.setEmail("owner@test.com");
            u.setPasswordHash(passwordEncoder.encode("password123"));
            u.setFullName("Test Owner");
            u.setStatus(UserStatus.ACTIVE);
            u.setRole(User.UserRole.RESTAURANT_OWNER);
            return userRepository.save(u);
        });
        log.info("Owner user: {}", owner.getId());

        // 2. Create customer user
        userRepository.findByEmail("customer@test.com").orElseGet(() -> {
            User u = new User();
            u.setEmail("customer@test.com");
            u.setPasswordHash(passwordEncoder.encode("password123"));
            u.setFullName("Test Customer");
            u.setStatus(UserStatus.ACTIVE);
            u.setRole(User.UserRole.CUSTOMER);
            return userRepository.save(u);
        });
        log.info("Customer user created");

        // 2b. Create dev-only admin user
        userRepository.findByEmail("admin@test.com").orElseGet(() -> {
            User u = new User();
            u.setEmail("admin@test.com");
            u.setPasswordHash(passwordEncoder.encode("password123"));
            u.setFullName("Dev Admin");
            u.setStatus(UserStatus.ACTIVE);
            u.setRole(User.UserRole.ADMIN);
            return userRepository.save(u);
        });
        log.info("Dev admin user ensured");

        // 3. Create test restaurant
        Restaurant restaurant = restaurantRepository.findBySlug("pizza-paradise").orElseGet(() -> {
            Restaurant r = new Restaurant();
            r.setOwnerUserId(owner.getId());
            r.setName("Pizza Paradise");
            r.setSlug("pizza-paradise");
            r.setDescription("The best pizza in town!");
            r.setCuisine("Italian");
            r.setPhone("555-0199");
            r.setAddressLine("123 Main St, Foodie City");
            r.setLatitude(new BigDecimal("40.712800"));
            r.setLongitude(new BigDecimal("-74.006000"));
            r.setLocation(GEOMETRY_FACTORY.createPoint(new Coordinate(-74.006000, 40.712800)));
            r.setStatus(RestaurantStatus.ACTIVE);
            r.setPrepTimeMinutes(30);
            r.setDeliveryRadiusMeters(5000);
            return restaurantRepository.save(r);
        });
        if (restaurant.getLocation() == null && restaurant.getLatitude() != null && restaurant.getLongitude() != null) {
            restaurant.setLocation(GEOMETRY_FACTORY.createPoint(
                    new Coordinate(restaurant.getLongitude().doubleValue(), restaurant.getLatitude().doubleValue())
            ));
            restaurant = restaurantRepository.save(restaurant);
        }
        log.info("Restaurant: {}", restaurant.getId());
        restaurantRepository.flush();

        var existingCategories = jdbcTemplate.queryForList(
                "SELECT id FROM menu_categories WHERE restaurant_id = ? ORDER BY sort_order ASC LIMIT 1",
                UUID.class,
                restaurant.getId()
        );
        UUID categoryId;
        if (existingCategories.isEmpty()) {
            categoryId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO menu_categories (id, restaurant_id, name, display_order, sort_order) VALUES (?, ?, ?, ?, ?)",
                    categoryId,
                    restaurant.getId(),
                    "Pizzas",
                    1,
                    1
            );
        } else {
            categoryId = existingCategories.get(0);
        }

        Integer menuCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM menu_items WHERE restaurant_id = ?",
                Integer.class,
                restaurant.getId()
        );
        if (menuCount == null || menuCount == 0) {
            jdbcTemplate.update(
                    "INSERT INTO menu_items (id, restaurant_id, category_id, name, description, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(),
                    restaurant.getId(),
                    categoryId,
                    "Margherita Pizza",
                    "Classic cheese and tomato pizza",
                    49900L,
                    true
            );
        } else {
            jdbcTemplate.update(
                    "UPDATE menu_items SET category_id = ? WHERE restaurant_id = ? AND category_id IS NULL",
                    categoryId,
                    restaurant.getId()
            );
        }

        log.info("Development test data seeded successfully!");
    }
}