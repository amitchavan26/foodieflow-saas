package com.fooddelivery.payment.application;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.payment.infrastructure.RefundRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RefundMetricsService implements RefundMetricsPort {

    private final RefundRepository refundRepository;

    @Override
    @Transactional(readOnly = true)
    public long sumProcessedRefundsInRange(Instant from, Instant to) {
        return refundRepository.sumProcessedAmountInRange(from, to);
    }
}
