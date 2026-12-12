package com.fooddelivery.delivery.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;

@Repository
public interface DeliveryPartnerRepository extends JpaRepository<DeliveryPartner, UUID> {

    Optional<DeliveryPartner> findByUserId(UUID userId);

    boolean existsByUserId(UUID userId);

    List<DeliveryPartner> findByUserIdIn(Collection<UUID> userIds);

    long countByStatus(DeliveryPartnerStatus status);

    @Query("""
            SELECT d FROM DeliveryPartner d
            WHERE (:status IS NULL OR d.status = :status)
            """)
    Page<DeliveryPartner> findForAdmin(
            @Param("status") DeliveryPartnerStatus status,
            Pageable pageable
    );

    @Query(value = """
            SELECT d.* FROM delivery_partners d
            WHERE d.status = 'ONLINE'
              AND d.current_location IS NOT NULL
              AND d.last_location_at IS NOT NULL
              AND d.last_location_at >= :cutoff
              AND ST_DWithin(
                  d.current_location,
                  ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                  :maxDistanceMeters
              )
            ORDER BY ST_Distance(
                         d.current_location,
                         ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography
                     ) ASC,
                     d.available_since ASC NULLS LAST,
                     d.id ASC
            FOR UPDATE SKIP LOCKED
            LIMIT 1
            """, nativeQuery = true)
    Optional<DeliveryPartner> findNearestAvailableForUpdate(
            @Param("lng") double longitude,
            @Param("lat") double latitude,
            @Param("maxDistanceMeters") double maxDistanceMeters,
            @Param("cutoff") Instant cutoff
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DeliveryPartner d
            SET d.status = com.fooddelivery.delivery.domain.DeliveryPartnerStatus.BUSY,
                d.updatedAt = :now
            WHERE d.id = :id
              AND d.status = com.fooddelivery.delivery.domain.DeliveryPartnerStatus.ONLINE
            """)
    int markBusyIfOnline(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DeliveryPartner d
            SET d.status = com.fooddelivery.delivery.domain.DeliveryPartnerStatus.ONLINE,
                d.availableSince = :now,
                d.updatedAt = :now
            WHERE d.userId = :userId
              AND d.status = com.fooddelivery.delivery.domain.DeliveryPartnerStatus.BUSY
            """)
    int markOnlineAfterDelivery(@Param("userId") UUID userId, @Param("now") Instant now);
}
