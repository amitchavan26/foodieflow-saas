package com.fooddelivery.delivery.application;

public interface DeliveryMetricsPort {

    DriverStatusCounts getDriverCounts();

    record DriverStatusCounts(long onlineDrivers, long busyDrivers) {
    }
}
