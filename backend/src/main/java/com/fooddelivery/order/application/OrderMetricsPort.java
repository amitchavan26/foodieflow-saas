package com.fooddelivery.order.application;

import java.time.Instant;
import java.util.Map;

public interface OrderMetricsPort {

    OrderMetricsSummary getOrderMetrics(Instant from, Instant to);

    record OrderMetricsSummary(Map<String, Long> ordersByStatus, long gmvInCents) {
    }
}
