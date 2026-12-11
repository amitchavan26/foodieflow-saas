package com.fooddelivery.delivery.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class DispatchRetryScheduler {

    private final DispatchService dispatchService;

    @Scheduled(fixedDelayString = "${app.dispatch.retry-delay-ms:15000}")
    public void retryUnassignedReadyOrders() {
        dispatchService.retryUnassignedReadyOrders();
    }
}
