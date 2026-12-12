package com.fooddelivery.delivery.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.delivery.domain.DeliveryPartner;

public record AdminDriverResponse(
        UUID id,
        UUID userId,
        String fullName,
        String vehicleType,
        String licenseNumber,
        String status,
        String suspensionReason,
        boolean hasLocation,
        Instant lastLocationAt,
        Instant availableSince,
        Instant createdAt,
        boolean hasActiveDelivery,
        String warning
) {
    public static AdminDriverResponse fromEntity(
            DeliveryPartner p,
            String fullName,
            boolean hasActiveDelivery,
            String warning
    ) {
        return new AdminDriverResponse(
                p.getId(),
                p.getUserId(),
                fullName,
                p.getVehicleType(),
                p.getLicenseNumber(),
                p.getStatus().name(),
                p.getSuspensionReason(),
                p.getCurrentLocation() != null,
                p.getLastLocationAt(),
                p.getAvailableSince(),
                p.getCreatedAt(),
                hasActiveDelivery,
                warning
        );
    }
}
