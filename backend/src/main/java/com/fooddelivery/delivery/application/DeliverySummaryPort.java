package com.fooddelivery.delivery.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface DeliverySummaryPort {

    Map<UUID, DeliverySummary> findByOrderIds(Collection<UUID> orderIds);

    record DeliverySummary(
            UUID orderId,
            UUID driverUserId,
            String driverFirstName,
            String deliveryStatus
    ) {
    }
}
