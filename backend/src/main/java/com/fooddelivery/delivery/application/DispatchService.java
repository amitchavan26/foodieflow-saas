package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.fooddelivery.common.event.DriverAssignedEvent;
import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.order.application.OrderDeliveryPort;
import com.fooddelivery.order.application.OrderDeliveryPort.DispatchableOrder;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery;
import com.fooddelivery.restaurant.application.RestaurantDispatchQuery.RestaurantDispatchInfo;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DispatchService {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final DeliveryRepository deliveryRepository;
    private final OrderDeliveryPort orderDeliveryPort;
    private final RestaurantDispatchQuery restaurantDispatchQuery;
    private final UserAccountPort userAccountPort;
    private final ApplicationEventPublisher eventPublisher;
    private final PlatformTransactionManager transactionManager;

    @Value("${app.dispatch.location-max-age-seconds:300}")
    private long locationMaxAgeSeconds = 300L;

    @Value("${app.dispatch.max-distance-meters:15000}")
    private double maxDistanceMeters = 15_000.0;

    @Value("${app.dispatch.retry-batch-size:20}")
    private int retryBatchSize = 20;

    public boolean dispatchOrder(UUID orderId) {
        if (orderId == null) {
            return false;
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Boolean assigned = tx.execute(txStatus -> {
            DispatchableOrder order = orderDeliveryPort.findOrderForDispatch(orderId).orElse(null);
            if (order == null || !"READY".equals(order.status()) || order.deliveryPartnerId() != null) {
                return false;
            }
            if (deliveryRepository.findByOrderId(orderId).isPresent()) {
                return false;
            }

            RestaurantDispatchInfo rest = restaurantDispatchQuery
                    .findRestaurantForDispatch(order.restaurantId())
                    .orElse(null);
            if (rest == null || !rest.hasLocation()) {
                log.warn("Cannot dispatch order {}: restaurant {} has no valid location or is inactive",
                        orderId, order.restaurantId());
                return false;
            }

            Instant now = Instant.now();
            Instant cutoff = now.minusSeconds(Math.max(1L, locationMaxAgeSeconds));

            DeliveryPartner candidate = deliveryPartnerRepository.findNearestAvailableForUpdate(
                    rest.longitude(),
                    rest.latitude(),
                    maxDistanceMeters,
                    cutoff
            ).orElse(null);

            if (candidate == null) {
                log.debug("No eligible ONLINE driver within {}m for order {}", maxDistanceMeters, orderId);
                return false;
            }

            UUID candidateId = candidate.getId();
            UUID candidateUserId = candidate.getUserId();
            String candidateVehicleType = candidate.getVehicleType();

            if (!orderDeliveryPort.assignDriverIfReady(order.orderId(), candidateUserId, now)) {
                txStatus.setRollbackOnly();
                return false;
            }

            if (deliveryPartnerRepository.markBusyIfOnline(candidateId, now) != 1) {
                txStatus.setRollbackOnly();
                return false;
            }

            Delivery delivery = new Delivery();
            delivery.setOrderId(order.orderId());
            delivery.setRestaurantId(order.restaurantId());
            delivery.setDriverUserId(candidateUserId);
            delivery.setStatus(DeliveryStatus.ASSIGNED);
            delivery.setAssignedAt(now);

            try {
                deliveryRepository.saveAndFlush(delivery);
            } catch (DataIntegrityViolationException duplicate) {
                txStatus.setRollbackOnly();
                return false;
            }

            Map<UUID, String> names = userAccountPort.findFirstNamesByIds(List.of(candidateUserId));
            String driverFirstName = names.getOrDefault(candidateUserId, "Driver");

            eventPublisher.publishEvent(new DriverAssignedEvent(
                    order.orderId(),
                    order.restaurantId(),
                    order.customerUserId(),
                    candidateUserId,
                    driverFirstName,
                    candidateVehicleType,
                    now
            ));
            log.info("Assigned driver {} to order {} (restaurant={})",
                    candidateUserId, order.orderId(), order.restaurantId());
            return true;
        });
        return Boolean.TRUE.equals(assigned);
    }

    public int retryUnassignedReadyOrders() {
        List<DispatchableOrder> waitingOrders = orderDeliveryPort.findUnassignedReadyOrders(retryBatchSize);
        int assignedCount = 0;
        for (DispatchableOrder waiting : waitingOrders) {
            if (dispatchOrder(waiting.orderId())) {
                assignedCount++;
            }
        }
        return assignedCount;
    }
}
