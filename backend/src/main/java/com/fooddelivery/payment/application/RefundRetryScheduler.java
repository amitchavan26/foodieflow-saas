package com.fooddelivery.payment.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class RefundRetryScheduler {

    private final RefundService refundService;

    @Scheduled(fixedDelayString = "${app.refunds.retry-delay-ms:60000}")
    public void retryPendingRefunds() {
        refundService.retryPendingRefunds();
    }
}
