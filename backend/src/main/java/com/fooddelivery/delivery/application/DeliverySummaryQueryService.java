package com.fooddelivery.delivery.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeliverySummaryQueryService implements DeliverySummaryPort {

    private final DeliveryRepository deliveryRepository;
    private final UserAccountPort userAccountPort;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, DeliverySummary> findByOrderIds(Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<Delivery> deliveries = deliveryRepository.findByOrderIdIn(orderIds);
        if (deliveries.isEmpty()) {
            return Map.of();
        }
        Set<UUID> driverIds = deliveries.stream()
                .map(Delivery::getDriverUserId)
                .collect(Collectors.toSet());
        Map<UUID, String> driverNames = userAccountPort.findFirstNamesByIds(driverIds);

        Map<UUID, DeliverySummary> result = new HashMap<>();
        for (Delivery d : deliveries) {
            result.put(d.getOrderId(), new DeliverySummary(
                    d.getOrderId(),
                    d.getDriverUserId(),
                    driverNames.getOrDefault(d.getDriverUserId(), "Driver"),
                    d.getStatus().name()
            ));
        }
        return result;
    }
}
