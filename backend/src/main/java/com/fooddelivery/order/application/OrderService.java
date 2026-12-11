package com.fooddelivery.order.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.order.api.dto.CreateOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderResponse;
import com.fooddelivery.order.api.dto.OrderResponse;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderPlacedEvent;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.restaurant.application.MenuCatalogQuery;
import com.fooddelivery.restaurant.application.MenuCatalogQuery.CatalogItem;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService implements OrderPaymentService {

    private final OrderRepository orderRepository;
    private final MenuCatalogQuery menuCatalogQuery;
    private final PaymentGateway paymentGateway;
    private final ApplicationEventPublisher eventPublisher;
    private final OrderTrackingService trackingService;

    private static final String SUPPORTED_CURRENCY = "INR";

    // Configurable order cap in paise (minor units); default 1,000,000 = Rs 10,000.
    @Value("${app.orders.max-total-cents:1000000}")
    private long maxOrderTotalCents = 1_000_000L;

    @Transactional
    public CreateOrderResponse createOrder(UUID restaurantId, UUID customerUserId, CreateOrderRequest request) {
        var restaurant = menuCatalogQuery.findOrderableRestaurant(restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        if (!restaurant.canAcceptOrders()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Restaurant is not accepting orders");
        }

        List<UUID> requestedIds = request.items().stream()
                .map(CreateOrderRequest.OrderItemRequest::menuItemId)
                .toList();
        Map<UUID, CatalogItem> catalogById = menuCatalogQuery.findItems(restaurantId, requestedIds).stream()
                .collect(Collectors.toMap(CatalogItem::id, Function.identity()));

        Order order = new Order();
        order.setRestaurantId(restaurantId);
        order.setCustomerUserId(customerUserId);
        order.setDeliveryAddress(request.deliveryAddress().trim());
        order.setStatus(OrderStatus.PENDING_PAYMENT);

        long total = 0L;
        for (CreateOrderRequest.OrderItemRequest line : request.items()) {
            CatalogItem catalogItem = catalogById.get(line.menuItemId());
            if (catalogItem == null || !catalogItem.isOrderable()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Menu item is unavailable: " + line.menuItemId()
                );
            }
            OrderItem item = OrderItem.snapshot(
                    order,
                    catalogItem.id(),
                    catalogItem.name(),
                    catalogItem.priceInCents(),
                    line.quantity()
            );
            order.addItem(item);
            total += item.lineTotalInCents();

            // Check for order total overflow or excessive amount
            if (total > maxOrderTotalCents) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Order total exceeds maximum allowed amount");
            }
        }
        if (total <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Order total must be greater than zero");
        }
        order.setTotalAmountInCents(total);

        Order saved = orderRepository.save(order);

        PaymentGateway.PspOrder pspOrder = paymentGateway.createOrder(saved.getId(), total);
        saved.setPspOrderId(pspOrder.pspOrderId());
        orderRepository.save(saved);

        return new CreateOrderResponse(
                saved.getId(),
                pspOrder.pspOrderId(),
                pspOrder.amountInCents(),
                pspOrder.currency(),
                pspOrder.publicKeyId(),
                "FoodieFlow",
                "Order payment"
        );
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> listMyOrders(UUID customerUserId, Pageable pageable) {
        return orderRepository.findByCustomerUserIdOrderByCreatedAtDesc(customerUserId, pageable)
                .map(OrderResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(UUID orderId, UUID customerUserId) {
        return orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .map(OrderResponse::fromEntity)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    @Override
    @Transactional
    public PaymentMarkResult markPaid(UUID orderId, String pspOrderId, Long paidAmountInCents, String currency) {
        Order order = null;
        if (orderId != null) {
            order = orderRepository.findById(orderId).orElse(null);
        }
        if (order == null && pspOrderId != null && !pspOrderId.isBlank()) {
            order = orderRepository.findByPspOrderId(pspOrderId).orElse(null);
        }
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found for payment");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            log.warn("Ignoring payment webhook for already CANCELLED order {} (pspOrderId={}, paidAmount={})",
                    order.getId(), pspOrderId, paidAmountInCents);
            return PaymentMarkResult.ORDER_CANCELLED;
        }
        if (currency == null || !SUPPORTED_CURRENCY.equalsIgnoreCase(currency.trim())) {
            log.warn("Rejecting payment webhook currency mismatch for order {}: expected={}, actual={}",
                    order.getId(), SUPPORTED_CURRENCY, currency);
            return PaymentMarkResult.CURRENCY_MISMATCH;
        }
        if (paidAmountInCents == null || !paidAmountInCents.equals(order.getTotalAmountInCents())) {
            log.warn("Rejecting payment webhook amount mismatch for order {}: expected={}, actual={}",
                    order.getId(), order.getTotalAmountInCents(), paidAmountInCents);
            return PaymentMarkResult.AMOUNT_MISMATCH;
        }
        if (pspOrderId != null && !pspOrderId.isBlank() && order.getPspOrderId() == null) {
            order.setPspOrderId(pspOrderId);
        }
        if (!order.markPaid()) {
            log.info("Ignoring duplicate payment for order {} in status {}", order.getId(), order.getStatus());
            return PaymentMarkResult.ALREADY_PAID;
        }
        orderRepository.save(order);
        eventPublisher.publishEvent(new OrderPlacedEvent(
                order.getId(),
                order.getRestaurantId(),
                order.getCustomerUserId(),
                order.getTotalAmountInCents()
        ));
        trackingService.emitStatus(
                order.getId(),
                OrderStatus.PAID,
                "Payment confirmed. The restaurant can now accept your order."
        );
        return PaymentMarkResult.MARKED_PAID;
    }
}

