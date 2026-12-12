package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.event.OrderDeliveredEvent;
import com.fooddelivery.common.event.OrderPickedUpEvent;
import com.fooddelivery.delivery.api.dto.CustomerDeliveryResponse;
import com.fooddelivery.delivery.api.dto.DriverOrderResponse;
import com.fooddelivery.delivery.api.dto.DriverProfileResponse;
import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.domain.DeliveryStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.application.OrderDeliveryPort;
import com.fooddelivery.order.application.OrderDeliveryPort.CustomerOrderSummary;
import com.fooddelivery.order.application.OrderDeliveryPort.DispatchableOrder;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery.RestaurantDispatchInfo;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DriverService {

    private static final List<DeliveryStatus> ACTIVE_DELIVERY_STATUSES =
            List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final DeliveryRepository deliveryRepository;
    private final OrderDeliveryPort orderDeliveryPort;
    private final RestaurantDispatchQuery restaurantDispatchQuery;
    private final UserAccountPort userAccountPort;
    private final DispatchService dispatchService;
    private final ApplicationEventPublisher eventPublisher;
    private final PlatformTransactionManager transactionManager;

    public DriverProfileResponse getProfile(UUID driverUserId) {
        DeliveryPartner partner = requirePartner(driverUserId);
        return DriverProfileResponse.fromEntity(partner);
    }

    public DriverProfileResponse updateAvailability(UUID driverUserId, boolean online) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        DriverProfileResponse updated = tx.execute(status -> {
            DeliveryPartner partner = requireActiveDriverRoleState(driverUserId);
            if (partner.getStatus() == DeliveryPartnerStatus.BUSY) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Cannot change availability while assigned to an active delivery"
                );
            }
            if (online) {
                if (partner.getStatus() == DeliveryPartnerStatus.OFFLINE) {
                    partner.setStatus(DeliveryPartnerStatus.ONLINE);
                    partner.setAvailableSince(Instant.now());
                }
            } else {
                partner.setStatus(DeliveryPartnerStatus.OFFLINE);
                partner.setAvailableSince(null);
            }
            DeliveryPartner saved = deliveryPartnerRepository.saveAndFlush(partner);
            return DriverProfileResponse.fromEntity(saved);
        });

        if (updated != null && DeliveryPartnerStatus.ONLINE.name().equals(updated.status())) {
            dispatchService.retryUnassignedReadyOrders();
        }
        return updated;
    }

    public DriverProfileResponse updateLocation(UUID driverUserId, double latitude, double longitude) {
        if (!Double.isFinite(latitude) || latitude < -90.0 || latitude > 90.0
                || !Double.isFinite(longitude) || longitude < -180.0 || longitude > 180.0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid GPS coordinates");
        }

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        DriverProfileResponse updated = tx.execute(status -> {
            DeliveryPartner partner = requireActiveDriverRoleState(driverUserId);
            if (partner.getStatus() != DeliveryPartnerStatus.ONLINE
                    && partner.getStatus() != DeliveryPartnerStatus.BUSY) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Driver must be ONLINE or BUSY to update location (current status: " + partner.getStatus() + ")"
                );
            }
            partner.updateLocation(latitude, longitude, Instant.now());
            DeliveryPartner saved = deliveryPartnerRepository.saveAndFlush(partner);
            return DriverProfileResponse.fromEntity(saved);
        });

        if (updated != null && DeliveryPartnerStatus.ONLINE.name().equals(updated.status())) {
            dispatchService.retryUnassignedReadyOrders();
        }
        return updated;
    }

    public Page<DriverOrderResponse> listDriverOrders(UUID driverUserId, Boolean active, Pageable pageable) {
        requirePartner(driverUserId);
        Page<Delivery> deliveries;
        if (Boolean.TRUE.equals(active)) {
            deliveries = deliveryRepository.findByDriverUserIdAndStatusInOrderByAssignedAtDesc(
                    driverUserId, ACTIVE_DELIVERY_STATUSES, pageable);
        } else if (Boolean.FALSE.equals(active)) {
            deliveries = deliveryRepository.findByDriverUserIdAndStatusInOrderByAssignedAtDesc(
                    driverUserId, List.of(DeliveryStatus.DELIVERED), pageable);
        } else {
            deliveries = deliveryRepository.findByDriverUserIdOrderByAssignedAtDesc(driverUserId, pageable);
        }

        if (deliveries.isEmpty()) {
            return Page.empty(pageable);
        }

        Set<UUID> orderIds = deliveries.getContent().stream().map(Delivery::getOrderId).collect(Collectors.toSet());
        Map<UUID, DispatchableOrder> ordersById = orderDeliveryPort.findOrdersByIds(orderIds);

        Set<UUID> restaurantIds = deliveries.getContent().stream().map(Delivery::getRestaurantId).collect(Collectors.toSet());
        Map<UUID, RestaurantDispatchInfo> restaurantsById = restaurantDispatchQuery.findRestaurantsByIds(restaurantIds);

        Set<UUID> customerIds = ordersById.values().stream().map(DispatchableOrder::customerUserId).collect(Collectors.toSet());
        Map<UUID, String> customerNames = userAccountPort.findFirstNamesByIds(customerIds);

        return deliveries.map(delivery -> toDriverOrderResponse(
                delivery,
                ordersById.get(delivery.getOrderId()),
                restaurantsById.get(delivery.getRestaurantId()),
                customerNames
        ));
    }

    public DriverOrderResponse pickupOrder(UUID driverUserId, UUID orderId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(txStatus -> {
            requireActiveDriverRoleState(driverUserId);
            Delivery delivery = deliveryRepository.findByOrderIdAndDriverUserId(orderId, driverUserId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery order not found"));

            if (delivery.getStatus() != DeliveryStatus.ASSIGNED) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Order cannot be picked up in delivery status " + delivery.getStatus()
                );
            }

            Instant now = Instant.now();
            // Lock orders before deliveries to match adminForceCancel/adminReleaseDriver and prevent deadlocks.
            if (!orderDeliveryPort.markOutForDeliveryIfReady(orderId, driverUserId, now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Order is not READY for pickup");
            }
            if (deliveryRepository.markPickedUpIfAssigned(orderId, driverUserId, now) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Order cannot be picked up in current state");
            }

            DispatchableOrder order = orderDeliveryPort.findOrderForDispatch(orderId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            eventPublisher.publishEvent(new OrderPickedUpEvent(
                    orderId,
                    order.restaurantId(),
                    order.customerUserId(),
                    driverUserId,
                    now
            ));

            Delivery refreshed = deliveryRepository.findByOrderIdAndDriverUserId(orderId, driverUserId).orElseThrow();
            Map<UUID, RestaurantDispatchInfo> rests = restaurantDispatchQuery
                    .findRestaurantsByIds(List.of(refreshed.getRestaurantId()));
            Map<UUID, String> custNames = userAccountPort.findFirstNamesByIds(List.of(order.customerUserId()));
            return toDriverOrderResponse(refreshed, order, rests.get(refreshed.getRestaurantId()), custNames);
        });
    }

    public DriverOrderResponse deliverOrder(UUID driverUserId, UUID orderId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        DriverOrderResponse response = tx.execute(txStatus -> {
            requireActiveDriverRoleState(driverUserId);
            Delivery delivery = deliveryRepository.findByOrderIdAndDriverUserId(orderId, driverUserId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery order not found"));

            if (delivery.getStatus() != DeliveryStatus.PICKED_UP) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Order cannot be delivered in delivery status " + delivery.getStatus()
                );
            }

            Instant now = Instant.now();
            // Lock orders before deliveries to keep a consistent table lock order across modules.
            if (!orderDeliveryPort.markDeliveredIfOutForDelivery(orderId, driverUserId, now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Order is not OUT_FOR_DELIVERY");
            }
            if (deliveryRepository.markDeliveredIfPickedUp(orderId, driverUserId, now) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Order cannot be delivered in current state");
            }

            deliveryPartnerRepository.markOnlineAfterDelivery(driverUserId, now);

            DispatchableOrder order = orderDeliveryPort.findOrderForDispatch(orderId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            eventPublisher.publishEvent(new OrderDeliveredEvent(
                    orderId,
                    order.restaurantId(),
                    order.customerUserId(),
                    driverUserId,
                    now
            ));

            Delivery refreshed = deliveryRepository.findByOrderIdAndDriverUserId(orderId, driverUserId).orElseThrow();
            Map<UUID, RestaurantDispatchInfo> rests = restaurantDispatchQuery
                    .findRestaurantsByIds(List.of(refreshed.getRestaurantId()));
            Map<UUID, String> custNames = userAccountPort.findFirstNamesByIds(List.of(order.customerUserId()));
            return toDriverOrderResponse(refreshed, order, rests.get(refreshed.getRestaurantId()), custNames);
        });

        dispatchService.retryUnassignedReadyOrders();
        return response;
    }

    public CustomerDeliveryResponse getCustomerDeliveryInfo(UUID orderId, UUID customerUserId) {
        CustomerOrderSummary order = orderDeliveryPort.findCustomerOrderSummary(orderId, customerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        Delivery delivery = deliveryRepository.findByOrderId(orderId).orElse(null);
        if (delivery == null) {
            return new CustomerDeliveryResponse(
                    order.orderId(),
                    order.status(),
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }

        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(delivery.getDriverUserId()).orElse(null);
        Map<UUID, String> names = userAccountPort.findFirstNamesByIds(List.of(delivery.getDriverUserId()));
        String driverFirstName = names.getOrDefault(delivery.getDriverUserId(), "Driver");

        boolean shareCoarseLocation = "OUT_FOR_DELIVERY".equals(order.status())
                && partner != null
                && partner.getLatitude() != null
                && partner.getLongitude() != null;

        Double coarseLat = shareCoarseLocation ? round3Decimals(partner.getLatitude()) : null;
        Double coarseLng = shareCoarseLocation ? round3Decimals(partner.getLongitude()) : null;

        return new CustomerDeliveryResponse(
                order.orderId(),
                order.status(),
                true,
                driverFirstName,
                partner != null ? partner.getVehicleType() : null,
                delivery.getStatus().name(),
                coarseLat,
                coarseLng,
                delivery.getAssignedAt(),
                delivery.getPickedUpAt(),
                delivery.getDeliveredAt()
        );
    }

    private DeliveryPartner requirePartner(UUID driverUserId) {
        return deliveryPartnerRepository.findByUserId(driverUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver profile not found"));
    }

    private DeliveryPartner requireActiveDriverRoleState(UUID driverUserId) {
        DeliveryPartner partner = requirePartner(driverUserId);
        if (partner.getStatus() == DeliveryPartnerStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Driver profile is suspended");
        }
        if (partner.getStatus() == DeliveryPartnerStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Driver application is pending approval");
        }
        return partner;
    }

    private static DriverOrderResponse toDriverOrderResponse(
            Delivery delivery,
            DispatchableOrder order,
            RestaurantDispatchInfo rest,
            Map<UUID, String> customerNames
    ) {
        String customerFirstName = order != null
                ? customerNames.getOrDefault(order.customerUserId(), "Customer")
                : "Customer";
        return new DriverOrderResponse(
                delivery.getOrderId(),
                delivery.getStatus().name(),
                order != null ? order.status() : null,
                rest != null ? rest.name() : "Restaurant",
                rest != null ? rest.addressLine() : "",
                customerFirstName,
                order != null ? order.deliveryAddress() : "",
                order != null ? order.totalAmountInCents() : 0L,
                delivery.getAssignedAt(),
                delivery.getPickedUpAt(),
                delivery.getDeliveredAt()
        );
    }

    private static double round3Decimals(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
