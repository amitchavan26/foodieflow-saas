package com.fooddelivery.order.application;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.order.domain.OrderStatus;
import com.fooddelivery.order.infrastructure.OrderRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderMetricsService implements OrderMetricsPort {

    private final OrderRepository orderRepository;

    @Override
    @Transactional(readOnly = true)
    public OrderMetricsSummary getOrderMetrics(Instant from, Instant to) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            byStatus.put(status.name(), 0L);
        }
        for (Object[] row : orderRepository.countByStatusInRange(from, to)) {
            OrderStatus status = (OrderStatus) row[0];
            Long count = (Long) row[1];
            byStatus.put(status.name(), count != null ? count : 0L);
        }
        long gmv = orderRepository.sumGmvInRange(from, to);
        return new OrderMetricsSummary(byStatus, gmv);
    }
}
