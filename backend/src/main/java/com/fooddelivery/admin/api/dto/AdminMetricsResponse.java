package com.fooddelivery.admin.api.dto;

import java.time.Instant;
import java.util.Map;

public record AdminMetricsResponse(
        Instant from,
        Instant to,
        Map<String, Long> ordersByStatus,
        long gmvInCents,
        long refundedTotalInCents,
        long activeRestaurants,
        long onlineDrivers,
        long busyDrivers,
        Map<String, Long> usersByRole
) {
}
