package com.fooddelivery.payment.application;

import java.time.Instant;

public interface RefundMetricsPort {

    long sumProcessedRefundsInRange(Instant from, Instant to);
}
