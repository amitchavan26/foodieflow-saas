package com.fooddelivery.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.audit.AdminAuditService;
import com.fooddelivery.common.event.RefundRequestedEvent;
import com.fooddelivery.delivery.application.DeliveryAdminPort;
import com.fooddelivery.delivery.application.DeliverySummaryPort;
import com.fooddelivery.order.api.dto.CreateOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderResponse;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderPlacedEvent;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.application.RefundPort;
import com.fooddelivery.restaurant.application.MenuCatalogQuery;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery;
import com.fooddelivery.restaurant.application.RestaurantOwnershipQuery;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.user.application.UserAccountPort;

import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private MenuCatalogQuery menuCatalogQuery;
    @Mock private PaymentGateway paymentGateway;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private RestaurantOwnershipQuery restaurantOwnershipQuery;
    @Mock private UserAccountPort userAccountPort;
    @Mock private RefundPort refundPort;
    @Mock private DeliverySummaryPort deliverySummaryPort;
    @Mock private DeliveryAdminPort deliveryAdminPort;
    @Mock private RestaurantDispatchQuery restaurantDispatchQuery;
    @Mock private AdminAuditService adminAuditService;

    @InjectMocks
    private OrderService orderService;

    private UUID restaurantId;
    private UUID customerId;
    private UUID menuItemId;

    @BeforeEach
    void setUp() {
        restaurantId = UUID.randomUUID();
        customerId = UUID.randomUUID();
        menuItemId = UUID.randomUUID();
    }

    @Test
    void createOrder_pricesFromCatalog_notClientTotal() {
        when(menuCatalogQuery.findOrderableRestaurant(restaurantId)).thenReturn(Optional.of(
                new MenuCatalogQuery.OrderableRestaurant(restaurantId, customerId, RestaurantStatus.ACTIVE, false)
        ));
        when(menuCatalogQuery.findItems(eq(restaurantId), any())).thenReturn(List.of(
                new MenuCatalogQuery.CatalogItem(menuItemId, restaurantId, "Pizza", 49900, true, null)
        ));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            if (order.getId() == null) {
                try {
                    var idField = order.getClass().getSuperclass().getDeclaredField("id");
                    idField.setAccessible(true);
                    idField.set(order, UUID.randomUUID());
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            }
            return order;
        });
        when(paymentGateway.createOrder(any(), eq(99800L)))
                .thenReturn(new PaymentGateway.PspOrder("order_rzp_1", 99800L, "INR", "rzp_test"));

        CreateOrderRequest request = new CreateOrderRequest(
                "12 MG Road",
                List.of(new CreateOrderRequest.OrderItemRequest(menuItemId, 2))
        );

        CreateOrderResponse response = orderService.createOrder(restaurantId, customerId, request);

        assertThat(response.amount()).isEqualTo(99800L);
        assertThat(response.razorpayOrderId()).isEqualTo("order_rzp_1");
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository, atLeastOnce()).save(captor.capture());
        Order persisted = captor.getAllValues().get(0);
        assertThat(persisted.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(persisted.getItems()).hasSize(1);
        assertThat(persisted.getTotalAmountInCents()).isEqualTo(99800L);
    }

    @Test
    void createOrder_rejectsUnavailableRestaurant() {
        when(menuCatalogQuery.findOrderableRestaurant(restaurantId)).thenReturn(Optional.of(
                new MenuCatalogQuery.OrderableRestaurant(restaurantId, customerId, RestaurantStatus.ACTIVE, false)
        ));
        CreateOrderRequest request = new CreateOrderRequest(
                "12 MG Road",
                List.of(new CreateOrderRequest.OrderItemRequest(menuItemId, 1))
        );
        assertThatThrownBy(() -> orderService.createOrder(restaurantId, customerId, request))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void markPaid_publishesOrderPlacedEventOnce() {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        ReflectionTestUtils.setField(order, "id", orderId);
        order.setRestaurantId(restaurantId);
        order.setCustomerUserId(customerId);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmountInCents(500L);
        order.setDeliveryAddress("Home");

        Order paidOrder = new Order();
        ReflectionTestUtils.setField(paidOrder, "id", orderId);
        paidOrder.setRestaurantId(restaurantId);
        paidOrder.setCustomerUserId(customerId);
        paidOrder.setStatus(OrderStatus.PAID);
        paidOrder.setTotalAmountInCents(500L);
        paidOrder.setDeliveryAddress("Home");

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order), Optional.of(paidOrder));
        when(orderRepository.markPaidIfPending(eq(orderId), eq("order_rzp_1"), eq("pay_1"), any()))
                .thenReturn(1);

        var first = orderService.markPaid(orderId, "order_rzp_1", "pay_1", 500L, "INR");
        var second = orderService.markPaid(orderId, "order_rzp_1", "pay_1", 500L, "INR");

        assertThat(first).isEqualTo(OrderPaymentService.PaymentMarkResult.MARKED_PAID);
        assertThat(second).isEqualTo(OrderPaymentService.PaymentMarkResult.ALREADY_PAID);
        verify(eventPublisher).publishEvent(any(OrderPlacedEvent.class));
        verify(orderRepository).markPaidIfPending(eq(orderId), eq("order_rzp_1"), eq("pay_1"), any());
    }

    @Test
    void markPaid_rejectsAmountMismatch() {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        order.setRestaurantId(restaurantId);
        order.setCustomerUserId(customerId);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmountInCents(500L);
        order.setDeliveryAddress("Home");
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        var result = orderService.markPaid(orderId, "order_rzp_1", 400L, "INR");

        assertThat(result).isEqualTo(OrderPaymentService.PaymentMarkResult.AMOUNT_MISMATCH);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void markPaid_rejectsCurrencyMismatch() {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        order.setRestaurantId(restaurantId);
        order.setCustomerUserId(customerId);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmountInCents(500L);
        order.setDeliveryAddress("Home");
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        var result = orderService.markPaid(orderId, "order_rzp_1", 500L, "USD");

        assertThat(result).isEqualTo(OrderPaymentService.PaymentMarkResult.CURRENCY_MISMATCH);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void markPaid_recordsPendingRefundForAlreadyCancelledOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = new Order();
        ReflectionTestUtils.setField(order, "id", orderId);
        order.setRestaurantId(restaurantId);
        order.setCustomerUserId(customerId);
        order.setStatus(OrderStatus.CANCELLED);
        order.setTotalAmountInCents(500L);
        order.setDeliveryAddress("Home");
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);

        var result = orderService.markPaid(orderId, "order_rzp_1", "pay_late_1", 500L, "INR");

        assertThat(result).isEqualTo(OrderPaymentService.PaymentMarkResult.ORDER_CANCELLED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getPspPaymentId()).isEqualTo("pay_late_1");
        verify(orderRepository).save(order);
        verify(refundPort).createPendingRefund(eq(orderId), eq(500L), any());
        verify(eventPublisher).publishEvent(any(RefundRequestedEvent.class));
        verify(eventPublisher, never()).publishEvent(any(OrderPlacedEvent.class));
    }

    @Test
    void createOrder_enforcesConfigurableMaxOrderTotalCents() {
        ReflectionTestUtils.setField(orderService, "maxOrderTotalCents", 50_000L);
        when(menuCatalogQuery.findOrderableRestaurant(restaurantId)).thenReturn(Optional.of(
                new MenuCatalogQuery.OrderableRestaurant(restaurantId, customerId, RestaurantStatus.ACTIVE, false)
        ));
        when(menuCatalogQuery.findItems(eq(restaurantId), any())).thenReturn(List.of(
                new MenuCatalogQuery.CatalogItem(menuItemId, restaurantId, "Pizza", 30_000, true, null)
        ));

        CreateOrderRequest request = new CreateOrderRequest(
                "12 MG Road",
                List.of(new CreateOrderRequest.OrderItemRequest(menuItemId, 2))
        );

        assertThatThrownBy(() -> orderService.createOrder(restaurantId, customerId, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("maximum allowed amount");
    }
}
