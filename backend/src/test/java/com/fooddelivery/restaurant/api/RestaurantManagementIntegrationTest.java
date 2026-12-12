package com.fooddelivery.restaurant.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Collections;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.restaurant.application.RestaurantOnboardingService;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuCategoryRepository;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantOpeningHourRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest(properties = "app.menu.max-item-price-cents=100000")
@AutoConfigureMockMvc
class RestaurantManagementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuCategoryRepository menuCategoryRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private RestaurantOpeningHourRepository openingHourRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RestaurantOnboardingService onboardingService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User customerA;
    private User customerB;
    private User ownerB;
    private UUID restBId;
    private String customerAToken;
    private String customerBToken;
    private String ownerBToken;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        openingHourRepository.deleteAll();
        menuItemRepository.deleteAll();
        menuCategoryRepository.deleteAll();
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        customerA = createUser("cust-a@test.com", "Customer A", "7000000001", User.UserRole.CUSTOMER);
        customerB = createUser("cust-b@test.com", "Customer B", "7000000002", User.UserRole.CUSTOMER);
        ownerB = createUser("owner-b@test.com", "Owner B", "7000000003", User.UserRole.RESTAURANT_OWNER);

        Restaurant restB = new Restaurant();
        restB.setOwnerUserId(ownerB.getId());
        restB.setName("Owner B Bistro");
        restB.setSlug("owner-b-bistro");
        restB.setCuisine("Continental");
        restB.setPhone("7000000099");
        restB.setAddressLine("99 B Street");
        restB.updateCoordinates(new BigDecimal("19.076000"), new BigDecimal("72.877700"));
        restB.setStatus(RestaurantStatus.ACTIVE);
        restB.setPaused(false);
        restB.setPrepTimeMinutes(25);
        restB.setDeliveryRadiusMeters(5000);
        restBId = restaurantRepository.save(restB).getId();

        customerAToken = tokenFor(customerA);
        customerBToken = tokenFor(customerB);
        ownerBToken = tokenFor(ownerB);
    }

    @Test
    void authMe_requiresAuthenticationAndReturnsCurrentDbRole() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("cust-a@test.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void onboardingApproval_locationSearch_andPublicVisibility() throws Exception {
        // 401 without token, 403 for existing RESTAURANT_OWNER
        mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Spice Hub", 12.9716, 77.5946)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Duplicate Owner Rest", 12.9716, 77.5946)))
                .andExpect(status().isForbidden());

        // Validation error on onboard: empty name and bad coordinates -> 400
        mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Bad Coords", 95.0, 200.0)))
                .andExpect(status().isBadRequest());

        // Customer A applies -> 201 PENDING_APPROVAL, role stays CUSTOMER
        MvcResult onboardResult = mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Spice Hub", 12.9716, 77.5946)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.cuisine").value("Indian"))
                .andReturn();
        UUID restAId = UUID.fromString(objectMapper.readTree(onboardResult.getResponse().getContentAsString()).get("id").asText());

        // Customer cannot onboard twice -> 409
        mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Spice Hub 2", 12.9716, 77.5946)))
                .andExpect(status().isConflict());

        // Pending application visible on /onboard/status, but NOT publicly
        mockMvc.perform(get("/api/v1/restaurants/onboard/status")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(restAId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        mockMvc.perform(get("/api/v1/restaurants/" + restAId))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/restaurants/" + restAId + "/menu-items"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/restaurants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(restAId.toString()))));

        // Still CUSTOMER -> /owner/** returns 403
        mockMvc.perform(get("/api/v1/owner/restaurants/me")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        // Approve restaurant -> ACTIVE + role promoted to RESTAURANT_OWNER immediately in DB
        onboardingService.approveRestaurant(restAId);

        // Existing token now resolves RESTAURANT_OWNER from DB via /auth/me!
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("RESTAURANT_OWNER"));

        // Approved restaurant now shows up in nearby search & public detail
        mockMvc.perform(get("/api/v1/restaurants")
                        .param("lat", "12.9716")
                        .param("lng", "77.5946")
                        .param("radiusMeters", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(restAId.toString())));

        mockMvc.perform(get("/api/v1/restaurants/" + restAId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Spice Hub"))
                .andExpect(jsonPath("$.openingHours[0].dayOfWeek").value(1));

        // Update coordinates to Delhi (28.6139, 77.2090) -> moves PostGIS location!
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "latitude": 28.6139,
                                  "longitude": 77.2090,
                                  "prepTimeMinutes": 20
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prepTimeMinutes").value(20));

        // Old Bengaluru coordinates no longer find restA, Delhi coordinates do
        mockMvc.perform(get("/api/v1/restaurants")
                        .param("lat", "12.9716")
                        .param("lng", "77.5946")
                        .param("radiusMeters", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(restAId.toString()))));

        mockMvc.perform(get("/api/v1/restaurants")
                        .param("lat", "28.6139")
                        .param("lng", "77.2090")
                        .param("radiusMeters", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(restAId.toString())));
    }

    @Test
    void ownerCrud_pauseResume_validation_andBidirectionalTenancy() throws Exception {
        // Create and approve restaurant A for customerA
        MvcResult onboardResult = mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(onboardJson("Curry Kitchen", 12.9716, 77.5946)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID restAId = UUID.fromString(objectMapper.readTree(onboardResult.getResponse().getContentAsString()).get("id").asText());
        onboardingService.approveRestaurant(restAId);

        // Role checks: unauthenticated -> 401, CUSTOMER -> 403
        mockMvc.perform(get("/api/v1/owner/restaurants/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/owner/restaurants/me")
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isForbidden());

        // Owner A creates category and item
        MvcResult catARes = mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/categories")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mains\",\"sortOrder\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Mains"))
                .andReturn();
        UUID catAId = UUID.fromString(objectMapper.readTree(catARes.getResponse().getContentAsString()).get("id").asText());

        // Validation: price <= 0, negative, or > max-item-price-cents (100000) -> 400
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Free\",\"priceInCents\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Neg\",\"priceInCents\":-100}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Gold\",\"priceInCents\":200000}"))
                .andExpect(status().isBadRequest());

        // Validation on restaurant update: invalid lat/lng and name > 200 chars -> 400
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":91.0,\"longitude\":77.5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":12.9,\"longitude\":-181.0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "x".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());

        // Owner B creates a category in B; Owner A must NOT be able to assign B's category to A's item -> 404
        MvcResult catBRes = mockMvc.perform(post("/api/v1/owner/restaurants/" + restBId + "/categories")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"B Drinks\",\"sortOrder\":1}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID catBId = UUID.fromString(objectMapper.readTree(catBRes.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Cross Cat Item\",\"priceInCents\":25000,\"categoryId\":\"" + catBId + "\"}"))
                .andExpect(status().isNotFound());

        // Owner A creates item in A's category
        MvcResult itemARes = mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Butter Chicken\",\"description\":\"Rich curry\",\"priceInCents\":35000,\"categoryId\":\"" + catAId + "\",\"isAvailable\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryId").value(catAId.toString()))
                .andReturn();
        UUID itemAId = UUID.fromString(objectMapper.readTree(itemARes.getResponse().getContentAsString()).get("id").asText());

        // Pause -> hidden publicly; Resume -> visible publicly
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/pause")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paused").value(true));
        mockMvc.perform(get("/api/v1/restaurants/" + restAId))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/resume")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paused").value(false));
        mockMvc.perform(get("/api/v1/restaurants/" + restAId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.menuItems[0].id").value(itemAId.toString()));

        // Availability toggle hides from public menu while remaining in owner menu
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId + "/menu-items/" + itemAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isAvailable\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAvailable").value(false));
        mockMvc.perform(get("/api/v1/restaurants/" + restAId + "/menu-items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(itemAId.toString()));

        // Cross-tenant 404s: Owner B on A's restaurant, categories, items, pause, AND A's item/category under B's path
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/pause")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/categories")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId + "/categories/" + catAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hack\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/owner/restaurants/" + restAId + "/categories/" + catAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId + "/menu-items/" + itemAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priceInCents\":100}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/owner/restaurants/" + restAId + "/menu-items/" + itemAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        // Child ID from A under B's restaurant path -> 404
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restBId + "/menu-items/" + itemAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priceInCents\":100}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restBId + "/categories/" + catAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hack\"}"))
                .andExpect(status().isNotFound());

        // Soft delete item A -> excluded from owner list, deleted_at populated in DB
        mockMvc.perform(delete("/api/v1/owner/restaurants/" + restAId + "/menu-items/" + itemAId)
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        assertThat(menuItemRepository.findById(itemAId).orElseThrow().getDeletedAt()).isNotNull();

        // Delete category A -> 204
        mockMvc.perform(delete("/api/v1/owner/restaurants/" + restAId + "/categories/" + catAId)
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void allOwnerEndpoints_enforce401Unauthenticated_and403ForCustomer() throws Exception {
        UUID anyId = UUID.randomUUID();
        var calls = new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
                get("/api/v1/owner/restaurants/me"),
                patch("/api/v1/owner/restaurants/" + restBId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"),
                post("/api/v1/owner/restaurants/" + restBId + "/pause"),
                post("/api/v1/owner/restaurants/" + restBId + "/resume"),
                get("/api/v1/owner/restaurants/" + restBId + "/categories"),
                post("/api/v1/owner/restaurants/" + restBId + "/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cat\",\"sortOrder\":1}"),
                patch("/api/v1/owner/restaurants/" + restBId + "/categories/" + anyId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cat\"}"),
                delete("/api/v1/owner/restaurants/" + restBId + "/categories/" + anyId),
                get("/api/v1/owner/restaurants/" + restBId + "/menu-items"),
                post("/api/v1/owner/restaurants/" + restBId + "/menu-items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Item\",\"priceInCents\":100}"),
                patch("/api/v1/owner/restaurants/" + restBId + "/menu-items/" + anyId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Item\"}"),
                delete("/api/v1/owner/restaurants/" + restBId + "/menu-items/" + anyId)
        };
        for (var req : calls) {
            mockMvc.perform(req).andExpect(status().isUnauthorized());
        }

        // Fresh customer token for 403 checks
        var customerCalls = new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
                get("/api/v1/owner/restaurants/me"),
                patch("/api/v1/owner/restaurants/" + restBId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"),
                post("/api/v1/owner/restaurants/" + restBId + "/pause"),
                post("/api/v1/owner/restaurants/" + restBId + "/resume"),
                get("/api/v1/owner/restaurants/" + restBId + "/categories"),
                post("/api/v1/owner/restaurants/" + restBId + "/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cat\",\"sortOrder\":1}"),
                patch("/api/v1/owner/restaurants/" + restBId + "/categories/" + anyId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cat\"}"),
                delete("/api/v1/owner/restaurants/" + restBId + "/categories/" + anyId),
                get("/api/v1/owner/restaurants/" + restBId + "/menu-items"),
                post("/api/v1/owner/restaurants/" + restBId + "/menu-items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Item\",\"priceInCents\":100}"),
                patch("/api/v1/owner/restaurants/" + restBId + "/menu-items/" + anyId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Item\"}"),
                delete("/api/v1/owner/restaurants/" + restBId + "/menu-items/" + anyId)
        };
        for (var req : customerCalls) {
            mockMvc.perform(req.header("Authorization", "Bearer " + customerBToken))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void onboardingAndUpdate_ignoreProtectedFields_andCrossTenantResumeAndPostReturn404() throws Exception {
        UUID spoofedId = UUID.randomUUID();
        String spoofPayload = """
                {
                  "id": "%s",
                  "ownerUserId": "%s",
                  "status": "ACTIVE",
                  "name": "Spoof Check Kitchen",
                  "cuisine": "Thai",
                  "phone": "9998887776",
                  "addressLine": "10 Main Rd",
                  "latitude": 12.9716,
                  "longitude": 77.5946,
                  "prepTimeMinutes": 20,
                  "deliveryRadiusMeters": 4000
                }
                """.formatted(spoofedId, ownerB.getId());

        MvcResult res = mockMvc.perform(post("/api/v1/restaurants/onboard")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spoofPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.ownerUserId").value(customerA.getId().toString()))
                .andReturn();
        UUID restAId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
        assertThat(restAId).isNotEqualTo(spoofedId);

        onboardingService.approveRestaurant(restAId);

        // PATCH cannot override status, ownerUserId, or id either
        mockMvc.perform(patch("/api/v1/owner/restaurants/" + restAId)
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "id": "%s",
                                  "ownerUserId": "%s",
                                  "status": "SUSPENDED",
                                  "name": "Updated Safe Name"
                                }
                                """.formatted(spoofedId, ownerB.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(restAId.toString()))
                .andExpect(jsonPath("$.ownerUserId").value(customerA.getId().toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.name").value("Updated Safe Name"));

        // Owner B cross-tenant resume, POST category, POST menu-item on A -> 404
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/resume")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/categories")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Cross Cat\",\"sortOrder\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/owner/restaurants/" + restAId + "/menu-items")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Cross Item\",\"priceInCents\":5000}"))
                .andExpect(status().isNotFound());
    }

    private User createUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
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

    private String onboardJson(String name, double lat, double lng) {
        return """
                {
                  "name": "%s",
                  "description": "Authentic flavors",
                  "cuisine": "Indian",
                  "phone": "9876543210",
                  "addressLine": "42 MG Road",
                  "latitude": %s,
                  "longitude": %s,
                  "prepTimeMinutes": 25,
                  "deliveryRadiusMeters": 5000,
                  "openingHours": [
                    {"dayOfWeek": 1, "openTime": "09:00", "closeTime": "22:00", "closed": false},
                    {"dayOfWeek": 7, "closed": true}
                  ]
                }
                """.formatted(name, lat, lng);
    }
}
