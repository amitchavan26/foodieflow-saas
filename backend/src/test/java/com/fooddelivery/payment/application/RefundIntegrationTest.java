package com.fooddelivery.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.domain.Refund;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
class RefundIntegrationTest {

    @Autowired private RefundService refundService;
    @Autowired private OrderService orderService;
    @Autowired private RefundRepository refundRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private PaymentGateway paymentGateway;

    private UUID restaurantId;
    private UUID customerId;

    @BeforeEach
    void setUp() {
        refundRepository.deleteAll();
        orderRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM menu_items");
        jdbcTemplate.update("DELETE FROM menu_categories");
        jdbcTemplate.update("DELETE FROM restaurant_opening_hours");
        restaurantRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();

        User owner = new User();
        owner.setEmail("refund-owner@test.com");
        owner.setPasswordHash("hashed");
        owner.setFullName("Refund Owner");
        owner.setPhone("9100000001");
        owner.setRole(User.UserRole.RESTAURANT_OWNER);
        owner = userRepository.save(owner);

        User customer = new User();
        customer.setEmail("refund-cust@test.com");
        customer.setPasswordHash("hashed");
        customer.setFullName("Refund Customer");
        customer.setPhone("9100000002");
        customer.setRole(User.UserRole.CUSTOMER);
        customer = userRepository.save(customer);
        customerId = customer.getId();

        Restaurant rest = new Restaurant();
        rest.setOwnerUserId(owner.getId());
        rest.setName("Refund Kitchen");
        rest.setSlug("refund-kitchen");
        rest.setPhone("9100000003");
        rest.setAddressLine("10 Test Way");
        rest.setLatitude(BigDecimal.valueOf(12.9716));
        rest.setLongitude(BigDecimal.valueOf(77.5946));
        rest.setPrepTimeMinutes(20);
        rest.setDeliveryRadiusMeters(5000);
        rest.setStatus(RestaurantStatus.ACTIVE);
        restaurantId = restaurantRepository.save(rest).getId();
    }

    @Test
    @WithMockUser(username = "refund-owner@test.com", roles = {"RESTAURANT_OWNER"})
    void rejectOrder_triggersAfterCommitRefund_andMarksProcessed() {
        Order order = savePaidOrder("pay_rfnd_ok_1", 45000L);
        doReturn(new PaymentGateway.PspRefund("rfnd_psp_ok_1"))
                .when(paymentGateway).refund("pay_rfnd_ok_1", 45000L);

        orderService.rejectOrder(restaurantId, order.getId(), "Ingredients out of stock");

        Refund refund = refundRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.PROCESSED);
        assertThat(refund.getPspRefundId()).isEqualTo("rfnd_psp_ok_1");
        assertThat(refund.getReason()).isEqualTo("Ingredients out of stock");
        assertThat(refund.getFailureReason()).isNull();
        assertThat(refund.getAttempts()).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = "refund-owner@test.com", roles = {"RESTAURANT_OWNER"})
    void refundFailure_retriesAndEventuallyProcesses_respectingIdempotency() {
        Order order = savePaidOrder("pay_retry_1", 32000L);
        doThrow(new PaymentGatewayException("PSP timeout"))
                .doReturn(new PaymentGateway.PspRefund("rfnd_retry_success"))
                .when(paymentGateway).refund("pay_retry_1", 32000L);

        orderService.rejectOrder(restaurantId, order.getId(), "Oven issue");

        Refund first = refundRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(first.getStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getFailureReason()).contains("PSP timeout");

        int retried = refundService.retryPendingRefunds();
        assertThat(retried).isEqualTo(1);

        Refund second = refundRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(second.getStatus()).isEqualTo(RefundStatus.PROCESSED);
        assertThat(second.getPspRefundId()).isEqualTo("rfnd_retry_success");
        assertThat(second.getAttempts()).isEqualTo(2);
        assertThat(second.getFailureReason()).isNull();

        // Duplicate call or subsequent retry must skip PROCESSED refunds without hitting gateway
        refundService.processRefund(order.getId(), "pay_retry_1");
        int afterProcessedRetry = refundService.retryPendingRefunds();
        assertThat(afterProcessedRetry).isZero();
        verify(paymentGateway, times(2)).refund("pay_retry_1", 32000L);
    }

    @Test
    void retryPendingRefunds_stopsAfterMaxAttempts() {
        Order order = savePaidOrder("pay_max_fail_1", 15000L);
        refundService.createPendingRefund(order.getId(), 15000L, "Customer cancelled");
        doThrow(new PaymentGatewayException("Down"))
                .when(paymentGateway).refund("pay_max_fail_1", 15000L);

        for (int i = 0; i < 6; i++) {
            refundService.retryPendingRefunds();
        }

        Refund refund = refundRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(refund.getAttempts()).isEqualTo(5);
        verify(paymentGateway, times(5)).refund("pay_max_fail_1", 15000L);
    }

    @Test
    void processRefund_withMissingPspPaymentId_marksFailedWithoutCallingGateway() {
        Order order = savePaidOrder(null, 21000L);
        refundService.createPendingRefund(order.getId(), 21000L, "Late cancel");

        refundService.processRefund(order.getId(), null);

        Refund refund = refundRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(refund.getFailureReason()).contains("Missing PSP payment id");
        assertThat(refund.getAttempts()).isEqualTo(1);
        verify(paymentGateway, never()).refund(anyString(), anyLong());
    }

    private Order savePaidOrder(String pspPaymentId, long totalInCents) {
        Order order = new Order();
        order.setCustomerUserId(customerId);
        order.setRestaurantId(restaurantId);
        order.setStatus(OrderStatus.PAID);
        order.setTotalAmountInCents(totalInCents);
        order.setDeliveryAddress("55 Main Rd");
        order.setPspPaymentId(pspPaymentId);
        order.setPaidAt(Instant.now());
        return orderRepository.save(order);
    }
}
