package com.fooddelivery.order.application;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

import com.fooddelivery.common.audit.AdminAuditService;
import com.fooddelivery.common.event.OrderAcceptedEvent;
import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderDriverReleasedEvent;
import com.fooddelivery.common.event.OrderPaidEvent;
import com.fooddelivery.common.event.OrderPreparingEvent;
import com.fooddelivery.common.event.OrderReadyEvent;
import com.fooddelivery.common.event.OrderRejectedEvent;
import com.fooddelivery.common.event.RefundRequestedEvent;
import com.fooddelivery.delivery.application.DeliveryAdminPort;
import com.fooddelivery.delivery.application.DeliverySummaryPort;
import com.fooddelivery.order.api.dto.AdminOrderResponse;
import com.fooddelivery.order.api.dto.CreateOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderResponse;
import com.fooddelivery.order.api.dto.OrderResponse;
import com.fooddelivery.order.api.dto.OwnerOrderResponse;
import com.fooddelivery.order.api.dto.VerifyPaymentRequest;
import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderItem;
import com.fooddelivery.order.domain.OrderPlacedEvent;
import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;
import com.fooddelivery.payment.application.PaymentGateway;
import com.fooddelivery.payment.application.RefundPort;
import com.fooddelivery.restaurant.application.MenuCatalogQuery;
import com.fooddelivery.restaurant.application.MenuCatalogQuery.CatalogItem;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery.RestaurantDispatchInfo;
import com.fooddelivery.restaurant.application.RestaurantOwnershipQuery;
import com.fooddelivery.user.application.UserAccountPort;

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
    private final RestaurantOwnershipQuery restaurantOwnershipQuery;
    private final UserAccountPort userAccountPort;
    private final RefundPort refundPort;
    private final DeliverySummaryPort deliverySummaryPort;
    private final DeliveryAdminPort deliveryAdminPort;
    private final RestaurantDispatchQuery restaurantDispatchQuery;
    private final AdminAuditService adminAuditService;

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

    @Transactional(readOnly = true)
    public Page<OwnerOrderResponse> listOwnerOrders(UUID restaurantId, OrderStatus status, Pageable pageable) {
        restaurantOwnershipQuery.requireOwnedRestaurant(restaurantId);
        if (status == OrderStatus.PENDING_PAYMENT) {
            return Page.empty(pageable);
        }
        Page<Order> page = orderRepository.findOwnerOrders(restaurantId, status, pageable);
        Set<UUID> customerIds = page.getContent().stream()
                .map(Order::getCustomerUserId)
                .collect(Collectors.toSet());
        Map<UUID, String> firstNames = userAccountPort.findFirstNamesByIds(customerIds);
        Set<UUID> deliveryOrderIds = page.getContent().stream()
                .filter(o -> o.getDeliveryPartnerId() != null)
                .map(Order::getId)
                .collect(Collectors.toSet());
        Map<UUID, DeliverySummaryPort.DeliverySummary> deliveries = deliveryOrderIds.isEmpty()
                ? Map.of()
                : deliverySummaryPort.findByOrderIds(deliveryOrderIds);
        return page.map(order -> {
            DeliverySummaryPort.DeliverySummary summary = deliveries.get(order.getId());
            boolean assigned = summary != null || order.getDeliveryPartnerId() != null;
            return OwnerOrderResponse.fromEntity(
                    order,
                    firstNames.getOrDefault(order.getCustomerUserId(), "Customer"),
                    assigned,
                    summary != null ? summary.driverFirstName() : null,
                    summary != null ? summary.deliveryStatus() : null
            );
        });
    }

    @Transactional
    public OwnerOrderResponse acceptOrder(UUID restaurantId, UUID orderId) {
        restaurantOwnershipQuery.requireOwnedRestaurant(restaurantId);
        Order existing = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (existing.getStatus() != OrderStatus.PAID) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be accepted in status " + existing.getStatus()
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.acceptIfPaid(orderId, restaurantId, now);
        if (updated == 0) {
            Order current = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be accepted in status " + current.getStatus()
            );
        }

        Order saved = orderRepository.findByIdAndRestaurantId(orderId, restaurantId).orElseThrow();
        eventPublisher.publishEvent(new OrderAcceptedEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                now
        ));
        return toOwnerOrderResponse(saved);
    }

    @Transactional
    public OwnerOrderResponse rejectOrder(UUID restaurantId, UUID orderId, String rawReason) {
        restaurantOwnershipQuery.requireOwnedRestaurant(restaurantId);
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty() || reason.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection reason must be between 1 and 300 characters");
        }

        Order existing = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (existing.getStatus() != OrderStatus.PAID) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be rejected in status " + existing.getStatus()
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.rejectIfPaid(orderId, restaurantId, reason, now);
        if (updated == 0) {
            Order current = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be rejected in status " + current.getStatus()
            );
        }

        Order saved = orderRepository.findByIdAndRestaurantId(orderId, restaurantId).orElseThrow();
        refundPort.createPendingRefund(saved.getId(), saved.getTotalAmountInCents(), reason);
        eventPublisher.publishEvent(new OrderRejectedEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                saved.getTotalAmountInCents(),
                saved.getPspPaymentId(),
                reason,
                now
        ));
        return toOwnerOrderResponse(saved);
    }

    @Transactional
    public OwnerOrderResponse markPreparing(UUID restaurantId, UUID orderId) {
        restaurantOwnershipQuery.requireOwnedRestaurant(restaurantId);
        Order existing = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (existing.getStatus() != OrderStatus.ACCEPTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be marked PREPARING in status " + existing.getStatus()
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.markPreparingIfAccepted(orderId, restaurantId, now);
        if (updated == 0) {
            Order current = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be marked PREPARING in status " + current.getStatus()
            );
        }

        Order saved = orderRepository.findByIdAndRestaurantId(orderId, restaurantId).orElseThrow();
        eventPublisher.publishEvent(new OrderPreparingEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                now
        ));
        return toOwnerOrderResponse(saved);
    }

    @Transactional
    public OwnerOrderResponse markReady(UUID restaurantId, UUID orderId) {
        restaurantOwnershipQuery.requireOwnedRestaurant(restaurantId);
        Order existing = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (existing.getStatus() != OrderStatus.PREPARING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be marked READY in status " + existing.getStatus()
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.markReadyIfPreparing(orderId, restaurantId, now);
        if (updated == 0) {
            Order current = orderRepository.findByIdAndRestaurantId(orderId, restaurantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be marked READY in status " + current.getStatus()
            );
        }

        Order saved = orderRepository.findByIdAndRestaurantId(orderId, restaurantId).orElseThrow();
        eventPublisher.publishEvent(new OrderReadyEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                now
        ));
        return toOwnerOrderResponse(saved);
    }

    @Transactional
    public OrderResponse cancelOrder(UUID orderId, UUID customerUserId, String rawReason) {
        Order existing = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        OrderStatus targetObserved = existing.getStatus();
        if (targetObserved != OrderStatus.PENDING_PAYMENT && targetObserved != OrderStatus.PAID) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be cancelled in status " + targetObserved
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.cancelIfInStatus(orderId, customerUserId, targetObserved, now);
        if (updated == 0) {
            Order refreshed = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            if (targetObserved == OrderStatus.PENDING_PAYMENT && refreshed.getStatus() == OrderStatus.PAID) {
                targetObserved = OrderStatus.PAID;
                updated = orderRepository.cancelIfInStatus(orderId, customerUserId, OrderStatus.PAID, now);
                if (updated == 0) {
                    Order latest = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Order cannot be cancelled in status " + latest.getStatus()
                    );
                }
            } else {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Order cannot be cancelled in status " + refreshed.getStatus()
                );
            }
        }

        boolean refundRequired = (targetObserved == OrderStatus.PAID);
        String reason = (rawReason != null && !rawReason.isBlank())
                ? rawReason.trim()
                : "Cancelled by customer";

        Order saved = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId).orElseThrow();
        if (refundRequired) {
            refundPort.createPendingRefund(saved.getId(), saved.getTotalAmountInCents(), reason);
        }
        eventPublisher.publishEvent(new OrderCancelledEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                refundRequired,
                saved.getTotalAmountInCents(),
                saved.getPspPaymentId(),
                reason,
                now,
                true,
                null
        ));
        return OrderResponse.fromEntity(saved);
    }

    @Transactional
    public OrderResponse verifyCustomerPayment(UUID orderId, UUID customerUserId, VerifyPaymentRequest request) {
        Order order = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        String pspOrderId = order.getPspOrderId();
        if (pspOrderId == null || pspOrderId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order has no Razorpay payment session");
        }

        String paymentId = request.razorpayPaymentId().trim();
        String signature = request.razorpaySignature().trim();
        if (!paymentGateway.verifyPaymentSignature(pspOrderId, paymentId, signature)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment signature");
        }

        markPaid(
                order.getId(),
                pspOrderId,
                paymentId,
                order.getTotalAmountInCents(),
                SUPPORTED_CURRENCY
        );
        Order refreshed = orderRepository.findByIdAndCustomerUserId(orderId, customerUserId).orElseThrow();
        return OrderResponse.fromEntity(refreshed);
    }

    @Override
    @Transactional
    public PaymentMarkResult markPaid(
            UUID orderId,
            String pspOrderId,
            String pspPaymentId,
            Long paidAmountInCents,
            String currency
    ) {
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

        String cleanPspOrderId = (pspOrderId != null && !pspOrderId.isBlank()) ? pspOrderId.trim() : null;
        String cleanPaymentId = (pspPaymentId != null && !pspPaymentId.isBlank()) ? pspPaymentId.trim() : null;

        if (order.getStatus() == OrderStatus.CANCELLED) {
            return handleCancelledOrderPayment(order, cleanPaymentId);
        }

        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info("Ignoring duplicate payment for order {} in status {}", order.getId(), order.getStatus());
            return PaymentMarkResult.ALREADY_PAID;
        }

        Instant now = Instant.now();
        int updated = orderRepository.markPaidIfPending(order.getId(), cleanPspOrderId, cleanPaymentId, now);
        if (updated == 0) {
            Order refreshed = orderRepository.findById(order.getId()).orElse(order);
            if (refreshed.getStatus() == OrderStatus.CANCELLED) {
                return handleCancelledOrderPayment(refreshed, cleanPaymentId);
            }
            log.info("Ignoring duplicate payment for order {} in status {}", refreshed.getId(), refreshed.getStatus());
            return PaymentMarkResult.ALREADY_PAID;
        }

        eventPublisher.publishEvent(new OrderPlacedEvent(
                order.getId(),
                order.getRestaurantId(),
                order.getCustomerUserId(),
                order.getTotalAmountInCents()
        ));
        eventPublisher.publishEvent(new OrderPaidEvent(
                order.getId(),
                order.getRestaurantId(),
                order.getCustomerUserId(),
                order.getTotalAmountInCents(),
                now
        ));
        return PaymentMarkResult.MARKED_PAID;
    }

    private PaymentMarkResult handleCancelledOrderPayment(Order order, String cleanPaymentId) {
        log.warn("Payment webhook arrived for already CANCELLED order {} (pspPaymentId={}, paidAmount={}); creating refund",
                order.getId(), cleanPaymentId, order.getTotalAmountInCents());
        if (cleanPaymentId != null && (order.getPspPaymentId() == null || order.getPspPaymentId().isBlank())) {
            order.setPspPaymentId(cleanPaymentId);
            orderRepository.save(order);
        }
        String resolvedPaymentId = cleanPaymentId != null ? cleanPaymentId : order.getPspPaymentId();
        refundPort.createPendingRefund(
                order.getId(),
                order.getTotalAmountInCents(),
                "Payment captured after order cancellation"
        );
        eventPublisher.publishEvent(new RefundRequestedEvent(order.getId(), resolvedPaymentId, Instant.now()));
        return PaymentMarkResult.ORDER_CANCELLED;
    }

    private OwnerOrderResponse toOwnerOrderResponse(Order order) {
        Map<UUID, String> names = userAccountPort.findFirstNamesByIds(List.of(order.getCustomerUserId()));
        return OwnerOrderResponse.fromEntity(
                order,
                names.getOrDefault(order.getCustomerUserId(), "Customer")
        );
    }

    @Transactional(readOnly = true)
    public Page<AdminOrderResponse> listAdminOrders(
            OrderStatus status,
            UUID restaurantId,
            Instant from,
            Instant to,
            Pageable pageable
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be before or equal to 'to'");
        }
        Instant effectiveFrom = from != null ? from : Instant.EPOCH;
        Instant effectiveTo = to != null ? to : Instant.parse("2100-01-01T00:00:00Z");

        Page<Order> page = orderRepository.findForAdmin(status, restaurantId, effectiveFrom, effectiveTo, pageable);
        if (page.isEmpty()) {
            return Page.empty(pageable);
        }

        List<UUID> orderIds = page.getContent().stream().map(Order::getId).toList();
        Map<UUID, Order> ordersWithItems = orderRepository.findAllByIdInWithItems(orderIds).stream()
                .collect(Collectors.toMap(Order::getId, Function.identity()));

        Set<UUID> restaurantIds = page.getContent().stream().map(Order::getRestaurantId).collect(Collectors.toSet());
        Map<UUID, RestaurantDispatchInfo> restaurants = restaurantDispatchQuery.findRestaurantsByIds(restaurantIds);

        Set<UUID> customerIds = page.getContent().stream().map(Order::getCustomerUserId).collect(Collectors.toSet());
        Map<UUID, String> customerNames = userAccountPort.findFirstNamesByIds(customerIds);

        Map<UUID, DeliverySummaryPort.DeliverySummary> deliveries = deliverySummaryPort.findByOrderIds(orderIds);

        return page.map(o -> toAdminOrderResponse(
                ordersWithItems.getOrDefault(o.getId(), o),
                restaurants,
                customerNames,
                deliveries
        ));
    }

    @Transactional(readOnly = true)
    public AdminOrderResponse getAdminOrder(UUID orderId) {
        Order order = orderRepository.findByIdWithItems(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        Map<UUID, RestaurantDispatchInfo> restaurants = restaurantDispatchQuery
                .findRestaurantsByIds(List.of(order.getRestaurantId()));
        Map<UUID, String> customerNames = userAccountPort
                .findFirstNamesByIds(List.of(order.getCustomerUserId()));
        Map<UUID, DeliverySummaryPort.DeliverySummary> deliveries = deliverySummaryPort
                .findByOrderIds(List.of(order.getId()));
        return toAdminOrderResponse(order, restaurants, customerNames, deliveries);
    }

    @Transactional
    public AdminOrderResponse adminForceCancel(UUID orderId, UUID actorUserId, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty() || reason.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason must be between 1 and 300 characters");
        }

        Order existing = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        OrderStatus observed = existing.getStatus();
        if (observed == OrderStatus.DELIVERED || observed == OrderStatus.CANCELLED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be force-cancelled in status " + observed
            );
        }

        Instant now = Instant.now();
        int updated = orderRepository.forceCancelIfInStatus(orderId, observed, reason, now);
        if (updated == 0) {
            Order current = orderRepository.findById(orderId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order could not be force-cancelled (status changed to " + current.getStatus() + ")"
            );
        }

        Order saved = orderRepository.findByIdWithItems(orderId).orElseThrow();
        boolean refundRequired = saved.getPaidAt() != null;
        if (refundRequired) {
            refundPort.createPendingRefund(saved.getId(), saved.getTotalAmountInCents(), reason);
        }
        deliveryAdminPort.cancelActiveDeliveryAndReleaseDriver(saved.getId(), saved.getDeliveryPartnerId(), now);
        adminAuditService.record(actorUserId, "ORDER_FORCE_CANCEL", "ORDER", saved.getId(), reason);

        eventPublisher.publishEvent(new OrderCancelledEvent(
                saved.getId(),
                saved.getRestaurantId(),
                saved.getCustomerUserId(),
                refundRequired,
                saved.getTotalAmountInCents(),
                saved.getPspPaymentId(),
                reason,
                now,
                false,
                saved.getDeliveryPartnerId()
        ));

        return getAdminOrder(saved.getId());
    }

    @Transactional
    public AdminOrderResponse adminReleaseDriver(UUID orderId, UUID actorUserId, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty() || reason.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason must be between 1 and 300 characters");
        }

        Order existing = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (existing.getStatus() != OrderStatus.READY || existing.getDeliveryPartnerId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Driver can only be released on a READY order with an assigned driver"
            );
        }

        UUID driverUserId = existing.getDeliveryPartnerId();
        Instant now = Instant.now();
        int updated = orderRepository.releaseDriverIfReadyAndAssigned(orderId, driverUserId, now);
        if (updated == 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order changed concurrently before driver could be released"
            );
        }

        if (!deliveryAdminPort.releaseAssignedDriver(orderId, driverUserId, now)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Assigned delivery could not be released (already picked up or missing)"
            );
        }

        adminAuditService.record(actorUserId, "ORDER_RELEASE_DRIVER", "ORDER", orderId, reason);
        eventPublisher.publishEvent(new OrderDriverReleasedEvent(orderId, driverUserId, now));
        return getAdminOrder(orderId);
    }

    private AdminOrderResponse toAdminOrderResponse(
            Order order,
            Map<UUID, RestaurantDispatchInfo> restaurants,
            Map<UUID, String> customerNames,
            Map<UUID, DeliverySummaryPort.DeliverySummary> deliveries
    ) {
        RestaurantDispatchInfo rest = restaurants.get(order.getRestaurantId());
        DeliverySummaryPort.DeliverySummary deliv = deliveries.get(order.getId());
        return AdminOrderResponse.fromEntity(
                order,
                rest != null ? rest.name() : "Restaurant",
                customerNames.getOrDefault(order.getCustomerUserId(), "Customer"),
                deliv != null ? deliv.driverFirstName() : null,
                deliv != null ? deliv.deliveryStatus() : null
        );
    }
}
