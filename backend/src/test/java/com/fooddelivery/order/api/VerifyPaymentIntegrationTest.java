package com.fooddelivery.order.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fooddelivery.common.security.JwtService;
import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.payment.infrastructure.WebhookEventLogRepository;
import com.fooddelivery.restaurant.domain.MenuItem;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
class VerifyPaymentIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private WebhookEventLogRepository webhookEventLogRepository;
    @Autowired private NotificationOutboxRepository outboxRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private PaymentGateway paymentGateway;

    @Value("${razorpay.key-secret}")
    private String keySecret;

    @Value("${razorpay.webhook-secret}")
    private String webhookSecret;

    private User custA;
    private User custB;
    private User owner;
    private User driver;
    private Restaurant restaurant;
    private MenuItem menuItem;
    private String custAToken;
    private String custBToken;
    private String ownerToken;
    private String driverToken;

    @BeforeEach
    void setUp() {
        cleanAll();
        custA = saveUser("vp-a@test.com", "Alice", "9300000001", User.UserRole.CUSTOMER);
        custB = saveUser("vp-b@test.com", "Bob", "9300000002", User.UserRole.CUSTOMER);
        owner = saveUser("vp-own@test.com", "Owner", "9300000003", User.UserRole.RESTAURANT_OWNER);
        driver = saveUser("vp-drv@test.com", "Driver", "9300000004", User.UserRole.DRIVER);

        restaurant = new Restaurant();
        restaurant.setOwnerUserId(owner.getId());
        restaurant.setName("Verify Kitchen");
        restaurant.setSlug("verify-kitchen");
        restaurant.setPhone("9300000099");
        restaurant.setAddressLine("1 FC Rd");
        restaurant.updateCoordinates(new BigDecimal("18.520400"), new BigDecimal("73.856700"));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant = restaurantRepository.save(restaurant);
        menuItem = menuItemRepository.save(new MenuItem(restaurant.getId(), null, "Dosa", "Crispy", 15000L, true));

        custAToken = tokenFor(custA);
        custBToken = tokenFor(custB);
        ownerToken = tokenFor(owner);
        driverToken = tokenFor(driver);

        doReturn(new PaymentGateway.PspRefund("rfnd_vp_1"))
                .when(paymentGateway).refund(any(), org.mockito.ArgumentMatchers.anyLong());
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        webhookEventLogRepository.deleteAll();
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
    void verifyPayment_withoutTokenAndCookieOnlyPost_return401() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_401", 15000L);
        String paymentId = "pay_rzp_vp_401";
        String sig = hmacHex(keySecret, "order_rzp_vp_401|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .cookie(new Cookie("JWT", custAToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void verifyPayment_ownerAndDriver_return403() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_403", 15000L);
        String paymentId = "pay_rzp_vp_403";
        String sig = hmacHex(keySecret, "order_rzp_vp_403|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void verifyPayment_otherCustomer_returns404() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_404", 15000L);
        String paymentId = "pay_rzp_vp_404";
        String sig = hmacHex(keySecret, "order_rzp_vp_404|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void verifyPayment_invalidSignature_returns400AndLeavesPendingPayment() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_inv", 15000L);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"pay_rzp_vp_inv\",\"razorpaySignature\":\"bad_sig\"}"))
                .andExpect(status().isBadRequest());

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void verifyPayment_missingSignature_returns400() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_miss", 15000L);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"pay_rzp_vp_miss\",\"razorpaySignature\":\"\"}"))
                .andExpect(status().isBadRequest());

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void verifyPayment_signatureForAnotherOrder_returns400() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_target", 15000L);
        String paymentId = "pay_rzp_vp_other";
        String sigForOtherOrder = hmacHex(keySecret, "order_rzp_vp_DIFFERENT|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sigForOtherOrder + "\"}"))
                .andExpect(status().isBadRequest());

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void verifyPayment_validSignature_marksPaidAndCreatesSingleNotification() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_ok", 15000L);
        String paymentId = "pay_rzp_vp_ok";
        String sig = hmacHex(keySecret, "order_rzp_vp_ok|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        Order paid = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(paid.getPspPaymentId()).isEqualTo(paymentId);
        assertThat(paid.getPaidAt()).isNotNull();
        assertThat(outboxRepository.countByRecipientUserIdAndChannelAndReadAtIsNull(
                custA.getId(), NotificationChannel.IN_APP)).isEqualTo(1);
    }

    @Test
    void verifyPayment_alreadyPaid_isIdempotent() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_idem", 15000L);
        String paymentId = "pay_rzp_vp_idem";
        String sig = hmacHex(keySecret, "order_rzp_vp_idem|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        assertThat(outboxRepository.countByRecipientUserIdAndChannelAndReadAtIsNull(
                custA.getId(), NotificationChannel.IN_APP)).isEqualTo(1);
    }

    @Test
    void verifyPayment_webhookAfterVerify_returnsAlreadyPaidWithoutDuplicate() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_wh", 15000L);
        String paymentId = "pay_rzp_vp_wh";
        String sig = hmacHex(keySecret, "order_rzp_vp_wh|" + paymentId);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + paymentId + "\",\"razorpaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        String whPayload = "{\"id\":\"evt_vp_wh\",\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\""
                + paymentId + "\",\"order_id\":\"order_rzp_vp_wh\",\"amount\":15000,\"currency\":\"INR\",\"notes\":{\"order_id\":\""
                + order.getId() + "\"}}}}}";
        String whSig = hmacHex(webhookSecret, whPayload);
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", whSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(whPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value("already_paid"));

        assertThat(outboxRepository.countByRecipientUserIdAndChannelAndReadAtIsNull(
                custA.getId(), NotificationChannel.IN_APP)).isEqualTo(1);
    }

    @Test
    void verifyPayment_cancelledOrder_createsAndProcessesRefund() throws Exception {
        Order cancelled = saveOrder(custA.getId(), OrderStatus.CANCELLED, "order_rzp_vp_can", 15000L);
        String payCan = "pay_rzp_vp_can";
        String sigCan = hmacHex(keySecret, "order_rzp_vp_can|" + payCan);

        mockMvc.perform(post("/api/v1/orders/" + cancelled.getId() + "/verify-payment")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayPaymentId\":\"" + payCan + "\",\"razorpaySignature\":\"" + sigCan + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        Order cancelledAfter = orderRepository.findById(cancelled.getId()).orElseThrow();
        assertThat(cancelledAfter.getPspPaymentId()).isEqualTo(payCan);
        assertThat(refundRepository.findByOrderId(cancelled.getId())).isPresent()
                .get().extracting(r -> r.getStatus()).isEqualTo(RefundStatus.PROCESSED);
    }

    @Test
    void verifyPayment_rateLimitFilter_returns429AfterTenRequestsFromSameIp() throws Exception {
        Order order = saveOrder(custA.getId(), OrderStatus.PENDING_PAYMENT, "order_rzp_vp_rl", 15000L);
        String uniqueIp = "203.0.113.77";
        String body = "{\"razorpayPaymentId\":\"pay_rzp_vp_rl\",\"razorpaySignature\":\"bad_sig\"}";

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                            .header("X-Forwarded-For", uniqueIp)
                            .header("Authorization", "Bearer " + custAToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/verify-payment")
                        .header("X-Forwarded-For", uniqueIp)
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests());
    }

    private Order saveOrder(UUID custId, OrderStatus status, String pspOrderId, long amount) {
        Order o = new Order();
        o.setCustomerUserId(custId);
        o.setRestaurantId(restaurant.getId());
        o.setStatus(status);
        o.setPspOrderId(pspOrderId);
        o.setTotalAmountInCents(amount);
        o.setDeliveryAddress("10 Pune Rd");
        o.addItem(OrderItem.snapshot(o, menuItem.getId(), "Dosa", amount, 1));
        return orderRepository.save(o);
    }

    private User saveUser(String email, String fullName, String phone, User.UserRole role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash("hashed");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private String tokenFor(User u) {
        var details = new org.springframework.security.core.userdetails.User(
                u.getEmail(), u.getPasswordHash(),
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())));
        return jwtService.generateToken(details);
    }

    private static String hmacHex(String secret, String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    }
}
