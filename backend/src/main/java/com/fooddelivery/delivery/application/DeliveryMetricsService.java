package com.fooddelivery.delivery.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeliveryMetricsService implements DeliveryMetricsPort {

    private final DeliveryPartnerRepository deliveryPartnerRepository;

    @Override
    @Transactional(readOnly = true)
    public DriverStatusCounts getDriverCounts() {
        long online = deliveryPartnerRepository.countByStatus(DeliveryPartnerStatus.ONLINE);
        long busy = deliveryPartnerRepository.countByStatus(DeliveryPartnerStatus.BUSY);
        return new DriverStatusCounts(online, busy);
    }
}
