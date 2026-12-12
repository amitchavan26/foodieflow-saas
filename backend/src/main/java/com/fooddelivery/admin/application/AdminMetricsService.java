package com.fooddelivery.admin.application;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.admin.api.dto.AdminMetricsResponse;
import com.fooddelivery.delivery.application.DeliveryMetricsPort;
import com.fooddelivery.order.application.OrderMetricsPort;
import com.fooddelivery.payment.application.RefundMetricsPort;
import com.fooddelivery.restaurant.application.RestaurantMetricsPort;
import com.fooddelivery.user.application.UserMetricsPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminMetricsService {

    private static final long DEFAULT_WINDOW_DAYS = 30;
    private static final long MAX_WINDOW_DAYS = 366;

    private final OrderMetricsPort orderMetricsPort;
    private final RefundMetricsPort refundMetricsPort;
    private final RestaurantMetricsPort restaurantMetricsPort;
    private final DeliveryMetricsPort deliveryMetricsPort;
    private final UserMetricsPort userMetricsPort;

    @Transactional(readOnly = true)
    public AdminMetricsResponse getMetrics(Instant rawFrom, Instant rawTo) {
        Instant now = Instant.now();
        Instant to = rawTo != null ? rawTo : now;
        Instant from = rawFrom != null ? rawFrom : to.minus(DEFAULT_WINDOW_DAYS, ChronoUnit.DAYS);

        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be before or equal to 'to'");
        }
        if (Duration.between(from, to).toDays() > MAX_WINDOW_DAYS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Date range cannot exceed " + MAX_WINDOW_DAYS + " days"
            );
        }

        var orderSummary = orderMetricsPort.getOrderMetrics(from, to);
        long refundedTotal = refundMetricsPort.sumProcessedRefundsInRange(from, to);
        long activeRestaurants = restaurantMetricsPort.countActiveRestaurants();
        var driverCounts = deliveryMetricsPort.getDriverCounts();
        var usersByRole = userMetricsPort.countUsersByRole();

        return new AdminMetricsResponse(
                from,
                to,
                orderSummary.ordersByStatus(),
                orderSummary.gmvInCents(),
                refundedTotal,
                activeRestaurants,
                driverCounts.onlineDrivers(),
                driverCounts.busyDrivers(),
                usersByRole
        );
    }
}
