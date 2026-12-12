package com.fooddelivery.order.api;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class OrderControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID restA_Id;
    private UUID restB_Id;
    private UUID menuItemA_Id;
    private UUID customerA_OrderId;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

                User ownerA = new User();
        ownerA.setEmail("ownerA@test.com");
        ownerA.setPasswordHash("hashed");
        ownerA.setFullName("Owner A");
        ownerA.setPhone("1234567890");
        ownerA.setRole(User.UserRole.RESTAURANT_OWNER);
        ownerA = userRepository.save(ownerA);

        User ownerB = new User();
        ownerB.setEmail("ownerB@test.com");
        ownerB.setPasswordHash("hashed");
        ownerB.setFullName("Owner B");
        ownerB.setPhone("1234567891");
        ownerB.setRole(User.UserRole.RESTAURANT_OWNER);
        ownerB = userRepository.save(ownerB);

        Restaurant restA = new Restaurant();
        restA.setOwnerUserId(ownerA.getId());
        restA.setName("Rest A");
        restA.setSlug("rest-a");
        restA.setPhone("1234567890");
        restA.setAddressLine("Address A");
        restA.setLatitude(BigDecimal.valueOf(12.9716));
        restA.setLongitude(BigDecimal.valueOf(77.5946));
        restA.setPrepTimeMinutes(30);
        restA.setDeliveryRadiusMeters(5000);
        restA.setStatus(RestaurantStatus.ACTIVE);
        restA.setPaused(false);
        restA_Id = restaurantRepository.save(restA).getId();
        menuItemA_Id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                menuItemA_Id, restA_Id, "Margherita Pizza", 1500L, true);

        Restaurant restB = new Restaurant();
        restB.setOwnerUserId(ownerB.getId());
        restB.setName("Rest B");
        restB.setSlug("rest-b");
        restB.setPhone("1234567891");
        restB.setAddressLine("Address B");
        restB.setLatitude(BigDecimal.valueOf(12.9716));
        restB.setLongitude(BigDecimal.valueOf(77.5946));
        restB.setPrepTimeMinutes(30);
        restB.setDeliveryRadiusMeters(5000);
        restB.setStatus(RestaurantStatus.ACTIVE);
        restB.setPaused(false);
        restB_Id = restaurantRepository.save(restB).getId();

        User customerA = new User();
        customerA.setEmail("customerA@test.com");
        customerA.setPasswordHash("hashed");
        customerA.setFullName("Customer A");
        customerA.setPhone("1234567892");
        customerA.setRole(User.UserRole.CUSTOMER);
        customerA = userRepository.save(customerA);

        User customerB = new User();
        customerB.setEmail("customerB@test.com");
        customerB.setPasswordHash("hashed");
        customerB.setFullName("Customer B");
        customerB.setPhone("1234567893");
        customerB.setRole(User.UserRole.CUSTOMER);
        userRepository.save(customerB);

        Order orderA = new Order();
        orderA.setCustomerUserId(customerA.getId());
        orderA.setRestaurantId(restA_Id);
        orderA.setStatus(OrderStatus.PENDING_PAYMENT);
        orderA.setTotalAmountInCents(1500L);
        orderA.setDeliveryAddress("123 Customer A St");
        orderA.addItem(OrderItem.snapshot(orderA, menuItemA_Id, "Margherita Pizza", 1500L, 1));
        customerA_OrderId = orderRepository.save(orderA).getId();
    }

    @Test
    @WithMockUser(username = "customerB@test.com", roles = {"CUSTOMER"})
    void testIDOR_CustomerB_CannotReadCustomerA_Order() throws Exception {
        mockMvc.perform(get("/api/v1/orders/" + customerA_OrderId))
                .andDo(print())
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "customerA@test.com", roles = {"CUSTOMER"})
    void testCustomerA_CanReadOwnOrder() throws Exception {
        mockMvc.perform(get("/api/v1/orders/" + customerA_OrderId))
                .andDo(print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerA_OrderId.toString()));
    }
}