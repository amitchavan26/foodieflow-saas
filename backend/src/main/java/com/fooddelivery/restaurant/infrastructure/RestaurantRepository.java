package com.fooddelivery.restaurant.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;

@Repository
public interface RestaurantRepository extends JpaRepository<Restaurant, UUID> {

    @Query(value = """
        SELECT r.* FROM restaurants r
        WHERE r.status = 'ACTIVE'
          AND r.paused = FALSE
          AND r.deleted_at IS NULL
          AND ST_DWithin(r.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, :radiusMeters)
        ORDER BY ST_Distance(r.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography) ASC
        LIMIT 50
        """, nativeQuery = true)
    List<Restaurant> findNearbyRestaurants(
            @Param("lat") double latitude,
            @Param("lng") double longitude,
            @Param("radiusMeters") double radiusMeters
    );

    Optional<Restaurant> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsByOwnerUserIdAndDeletedAtIsNull(UUID ownerUserId);

    boolean existsByOwnerUserIdAndDeletedAtIsNullAndStatusNot(UUID ownerUserId, RestaurantStatus status);

    Optional<Restaurant> findByOwnerUserIdAndDeletedAtIsNull(UUID ownerUserId);

    Optional<Restaurant> findByOwnerUserIdAndDeletedAtIsNullAndStatusNot(UUID ownerUserId, RestaurantStatus status);

    Optional<Restaurant> findFirstByOwnerUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID ownerUserId);

    Optional<Restaurant> findByIdAndOwnerUserIdAndDeletedAtIsNull(UUID id, UUID ownerUserId);

    Optional<Restaurant> findByIdAndOwnerUserIdAndDeletedAtIsNullAndStatusNot(UUID id, UUID ownerUserId, RestaurantStatus status);

    Optional<Restaurant> findByIdAndStatusAndPausedFalseAndDeletedAtIsNull(UUID id, RestaurantStatus status);

    List<Restaurant> findByStatusAndPausedFalseAndDeletedAtIsNull(RestaurantStatus status);

    long countByStatusAndDeletedAtIsNull(RestaurantStatus status);

    @Query("""
            SELECT r FROM Restaurant r
            WHERE r.deletedAt IS NULL
              AND (:status IS NULL OR r.status = :status)
              AND (:search IS NULL OR LOWER(r.name) LIKE :search ESCAPE '\\' OR LOWER(COALESCE(r.cuisine, '')) LIKE :search ESCAPE '\\')
            """)
    Page<Restaurant> findForAdmin(
            @Param("status") RestaurantStatus status,
            @Param("search") String escapedLowerPattern,
            Pageable pageable
    );
}

