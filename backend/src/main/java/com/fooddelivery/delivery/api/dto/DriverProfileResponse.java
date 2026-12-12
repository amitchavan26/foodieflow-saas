package com.fooddelivery.delivery.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.delivery.domain.DeliveryPartner;

public record DriverProfileResponse(
        UUID id,
        UUID userId,
        String vehicleType,
        String licenseNumber,
        String status,
        boolean hasLocation,
        Double latitude,
        Double longitude,
        Instant lastLocationAt,
        Instant availableSince
) {
    public static DriverProfileResponse fromEntity(DeliveryPartner partner) {
        return new DriverProfileResponse(
                partner.getId(),
                partner.getUserId(),
                partner.getVehicleType(),
                partner.getLicenseNumber(),
                partner.getStatus().name(),
                partner.getCurrentLocation() != null,
                partner.getLatitude(),
                partner.getLongitude(),
                partner.getLastLocationAt(),
                partner.getAvailableSince()
        );
    }
}
