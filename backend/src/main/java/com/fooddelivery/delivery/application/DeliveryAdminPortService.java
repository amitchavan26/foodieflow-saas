package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.delivery.infrastructure.DeliveryRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeliveryAdminPortService implements DeliveryAdminPort {

    private final DeliveryRepository deliveryRepository;
    private final DeliveryPartnerRepository deliveryPartnerRepository;

    @Override
    @Transactional
    public void cancelActiveDeliveryAndReleaseDriver(UUID orderId, UUID driverUserId, Instant now) {
        deliveryRepository.cancelActiveDelivery(orderId, now);
        if (driverUserId != null) {
            deliveryPartnerRepository.markOnlineAfterDelivery(driverUserId, now);
        }
    }

    @Override
    @Transactional
    public boolean releaseAssignedDriver(UUID orderId, UUID driverUserId, Instant now) {
        int deleted = deliveryRepository.deleteAssignedDeliveryIfStillAssigned(orderId, driverUserId);
        if (deleted != 1) {
            return false;
        }
        deliveryPartnerRepository.markOnlineAfterDelivery(driverUserId, now);
        return true;
    }
}
