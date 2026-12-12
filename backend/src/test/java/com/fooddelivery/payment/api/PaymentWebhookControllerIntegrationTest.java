package com.fooddelivery.payment.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.payment.infrastructure.WebhookEventLogRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentWebhookControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private WebhookEventLogRepository webhookEventLogRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockitoSpyBean private PaymentGateway paymentGateway;

    @Value("${razorpay.webhook-secret}")
    private String webhookSecret;

    private UUID orderId;
    private String pspOrderId;

    @BeforeEach
    void setUp() {
        refundRepository.deleteAll();
        webhookEventLogRepository.deleteAll();
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        User owner = new User();
        owner.setEmail("wh-owner@test.com");
        owner.setPasswordHash("hashed");
        owner.setFullName("WH Owner");
        owner.setPhone("9000000001");
        owner.setRole(User.UserRole.RESTAURANT_OWNER);
        owner = userRepository.save(owner);

        User customer = new User();
        customer.setEmail("wh-customer@test.com");
        customer.setPasswordHash("hashed");
        customer.setFullName("WH Customer");
        customer.setPhone("9000000002");
        customer.setRole(User.UserRole.CUSTOMER);
        customer = userRepository.save(customer);

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("WH Rest");
        rest.setSlug("wh-rest");
        rest.setPhone("9000000003");
        rest.setAddressLine("100 Test St");
        rest.setLatitude(BigDecimal.valueOf(12.9716));
        rest.setLongitude(BigDecimal.valueOf(77.5946));
        rest.setPrepTimeMinutes(25);
        rest.setDeliveryRadiusMeters(5000);
        rest.setStatus(RestaurantStatus.ACTIVE);
        rest = restaurantRepository.save(rest);

        UUID menuItemId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO menu_items (id, restaurant_id, name, price_in_cents, is_available) VALUES (?, ?, ?, ?, ?)",
                menuItemId, rest.getId(), "Pasta", 49900L, true);

        pspOrderId = "order_rzp_" + UUID.randomUUID().toString().substring(0, 8);
        Order order = new Order();
        order.setCustomerUserId(customer.getId());
        order.setRestaurantId(rest.getId());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmountInCents(49900L);
        order.setDeliveryAddress("221B Test St");
        order.setPspOrderId(pspOrderId);
        order.addItem(OrderItem.snapshot(order, menuItemId, "Pasta", 49900L, 1));
        orderId = orderRepository.save(order).getId();
    }

    @Test
    void paymentCaptured_marksOrderPaid_whenAmountAndCurrencyMatch() throws Exception {
        String eventId = "evt_cap_ok_" + UUID.randomUUID();
        String payload = """
                {
                  "id": "%s",
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_123",
                        "amount": 49900,
                        "currency": "INR",
                        "order_id": "%s",
                        "notes": { "order_id": "%s" }
                      }
                    }
                  }
                }
                """.formatted(eventId, pspOrderId, orderId);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));

        Order updated = orderRepository.findById(orderId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(updated.getPspPaymentId()).isEqualTo("pay_123");
        assertThat(updated.getPaidAt()).isNotNull();
        assertThat(webhookEventLogRepository.findByEventId(eventId)).isPresent();
    }

    @Test
    void orderPaid_marksOrderPaid_usingAmountPaidField() throws Exception {
        String eventId = "evt_ord_ok_" + UUID.randomUUID();
        String payload = """
                {
                  "id": "%s",
                  "event": "order.paid",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_from_order_paid_1",
                        "amount": 49900,
                        "currency": "INR",
                        "order_id": "%s"
                      }
                    },
                    "order": {
                      "entity": {
                        "id": "%s",
                        "amount": 49900,
                        "amount_paid": 49900,
                        "currency": "INR",
                        "notes": { "order_id": "%s" }
                      }
                    }
                  }
                }
                """.formatted(eventId, pspOrderId, pspOrderId, orderId);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));

        Order updated = orderRepository.findById(orderId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(updated.getPspPaymentId()).isEqualTo("pay_from_order_paid_1");
        assertThat(updated.getPaidAt()).isNotNull();
        assertThat(webhookEventLogRepository.findByEventId(eventId)).isPresent();
    }

    @Test
    void orderPaid_rejectsPartialAmountPaid_storesEventAndKeepsPendingPayment() throws Exception {
        String eventId = "evt_ord_mismatch_" + UUID.randomUUID();
        String payload = """
                {
                  "id": "%s",
                  "event": "order.paid",
                  "payload": {
                    "order": {
                      "entity": {
                        "id": "%s",
                        "amount": 49900,
                        "amount_paid": 10000,
                        "currency": "INR",
                        "notes": { "order_id": "%s" }
                      }
                    }
                  }
                }
                """.formatted(eventId, pspOrderId, orderId);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("amount_mismatch"));

        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(webhookEventLogRepository.findByEventId(eventId)).isPresent();
        assertThat(refundRepository.findByOrderId(orderId)).isEmpty();
    }

    @Test
    void paymentCaptured_rejectsCurrencyMismatch_storesEventAndKeepsPendingPayment() throws Exception {
        String eventId = "evt_curr_mismatch_" + UUID.randomUUID();
        String payload = """
                {
                  "id": "%s",
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_usd",
                        "amount": 49900,
                        "currency": "USD",
                        "order_id": "%s",
                        "notes": { "order_id": "%s" }
                      }
                    }
                  }
                }
                """.formatted(eventId, pspOrderId, orderId);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("currency_mismatch"));

        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(webhookEventLogRepository.findByEventId(eventId)).isPresent();
        assertThat(refundRepository.findByOrderId(orderId)).isEmpty();
    }

    @Test
    void paymentCaptured_doesNotMarkCancelledOrderPaid_andTriggersRefund() throws Exception {
        doReturn(new PaymentGateway.PspRefund("rfnd_late_cap_1"))
                .when(paymentGateway).refund(anyString(), anyLong());

        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);

        String eventId = "evt_cancelled_" + UUID.randomUUID();
        String payload = """
                {
                  "id": "%s",
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_cancelled",
                        "amount": 49900,
                        "currency": "INR",
                        "order_id": "%s",
                        "notes": { "order_id": "%s" }
                      }
                    }
                  }
                }
                """.formatted(eventId, pspOrderId, orderId);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("order_cancelled"));

        Order reloaded = orderRepository.findById(orderId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(reloaded.getPspPaymentId()).isEqualTo("pay_cancelled");
        assertThat(webhookEventLogRepository.findByEventId(eventId)).isPresent();

        var refund = refundRepository.findByOrderId(orderId).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.PROCESSED);
        assertThat(refund.getPspRefundId()).isEqualTo("rfnd_late_cap_1");
        assertThat(refund.getAmountInCents()).isEqualTo(49900L);
        assertThat(refund.getAttempts()).isEqualTo(1);
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
