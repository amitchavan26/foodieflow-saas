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

import com.fooddelivery.delivery.domain.Delivery;
import com.fooddelivery.delivery.domain.DeliveryStatus;

@Repository
public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    Optional<Delivery> findByOrderId(UUID orderId);

    Optional<Delivery> findByOrderIdAndDriverUserId(UUID orderId, UUID driverUserId);

    List<Delivery> findByOrderIdIn(Collection<UUID> orderIds);

    Page<Delivery> findByDriverUserIdOrderByAssignedAtDesc(UUID driverUserId, Pageable pageable);

    Page<Delivery> findByDriverUserIdAndStatusInOrderByAssignedAtDesc(
            UUID driverUserId,
            Collection<DeliveryStatus> statuses,
            Pageable pageable
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Delivery d
            SET d.status = com.fooddelivery.delivery.domain.DeliveryStatus.PICKED_UP,
                d.pickedUpAt = :now,
                d.updatedAt = :now
            WHERE d.orderId = :orderId
              AND d.driverUserId = :driverUserId
              AND d.status = com.fooddelivery.delivery.domain.DeliveryStatus.ASSIGNED
            """)
    int markPickedUpIfAssigned(
            @Param("orderId") UUID orderId,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Delivery d
            SET d.status = com.fooddelivery.delivery.domain.DeliveryStatus.DELIVERED,
                d.deliveredAt = :now,
                d.updatedAt = :now
            WHERE d.orderId = :orderId
              AND d.driverUserId = :driverUserId
              AND d.status = com.fooddelivery.delivery.domain.DeliveryStatus.PICKED_UP
            """)
    int markDeliveredIfPickedUp(
            @Param("orderId") UUID orderId,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Delivery d
            SET d.status = com.fooddelivery.delivery.domain.DeliveryStatus.CANCELLED,
                d.updatedAt = :now
            WHERE d.orderId = :orderId
              AND d.status IN (
                  com.fooddelivery.delivery.domain.DeliveryStatus.ASSIGNED,
                  com.fooddelivery.delivery.domain.DeliveryStatus.PICKED_UP
              )
            """)
    int cancelActiveDelivery(
            @Param("orderId") UUID orderId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM Delivery d
            WHERE d.orderId = :orderId
              AND d.driverUserId = :driverUserId
              AND d.status = com.fooddelivery.delivery.domain.DeliveryStatus.ASSIGNED
            """)
    int deleteAssignedDeliveryIfStillAssigned(
            @Param("orderId") UUID orderId,
            @Param("driverUserId") UUID driverUserId
    );
}
