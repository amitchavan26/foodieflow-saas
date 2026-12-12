package com.fooddelivery.delivery.domain;

import java.time.Instant;
import java.util.UUID;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

import com.fooddelivery.common.persistence.BaseAuditedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "delivery_partners")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryPartner extends BaseAuditedEntity {

    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), 4326);

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private UUID userId;

    @Column(name = "vehicle_type", length = 50)
    private String vehicleType;

    @Column(name = "license_number", length = 100)
    private String licenseNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DeliveryPartnerStatus status = DeliveryPartnerStatus.PENDING_APPROVAL;

    @Column(name = "current_location", columnDefinition = "geography(Point, 4326)")
    private Point currentLocation;

    @Column(name = "last_location_at")
    private Instant lastLocationAt;

    @Column(name = "available_since")
    private Instant availableSince;

    @Column(name = "suspension_reason", length = 300)
    private String suspensionReason;

    public void updateLocation(double latitude, double longitude, Instant now) {
        this.currentLocation = GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
        this.lastLocationAt = now != null ? now : Instant.now();
    }

    public Double getLatitude() {
        return currentLocation != null ? currentLocation.getY() : null;
    }

    public Double getLongitude() {
        return currentLocation != null ? currentLocation.getX() : null;
    }
}
