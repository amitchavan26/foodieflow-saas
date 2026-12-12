package com.fooddelivery.order.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.order.domain.Order;
import com.fooddelivery.order.domain.OrderStatus;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "items")
    Page<Order> findByCustomerUserIdOrderByCreatedAtDesc(UUID customerUserId, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndCustomerUserId(UUID id, UUID customerUserId);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndRestaurantId(UUID id, UUID restaurantId);

    Optional<Order> findByPspOrderId(String pspOrderId);

    @Query("""
            SELECT o FROM Order o
            WHERE o.status = com.fooddelivery.order.domain.OrderStatus.READY
              AND o.deliveryPartnerId IS NULL
            ORDER BY o.readyAt ASC NULLS LAST, o.createdAt ASC
            """)
    List<Order> findUnassignedReadyOrders(Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.deliveryPartnerId = :driverUserId,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.status = com.fooddelivery.order.domain.OrderStatus.READY
              AND o.deliveryPartnerId IS NULL
            """)
    int assignDriverIfReady(
            @Param("id") UUID id,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.OUT_FOR_DELIVERY,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.deliveryPartnerId = :driverUserId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.READY
            """)
    int markOutForDeliveryIfReady(
            @Param("id") UUID id,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.DELIVERED,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.deliveryPartnerId = :driverUserId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.OUT_FOR_DELIVERY
            """)
    int markDeliveredIfOutForDelivery(
            @Param("id") UUID id,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @EntityGraph(attributePaths = "items")
    @Query("""
            SELECT o FROM Order o
            WHERE o.restaurantId = :restaurantId
              AND o.paidAt IS NOT NULL
              AND o.status <> com.fooddelivery.order.domain.OrderStatus.PENDING_PAYMENT
              AND (:status IS NULL OR o.status = :status)
            ORDER BY o.createdAt DESC
            """)
    Page<Order> findOwnerOrders(
            @Param("restaurantId") UUID restaurantId,
            @Param("status") OrderStatus status,
            Pageable pageable
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.PAID,
                o.pspOrderId = COALESCE(o.pspOrderId, :pspOrderId),
                o.pspPaymentId = COALESCE(o.pspPaymentId, :pspPaymentId),
                o.paidAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.status = com.fooddelivery.order.domain.OrderStatus.PENDING_PAYMENT
            """)
    int markPaidIfPending(
            @Param("id") UUID id,
            @Param("pspOrderId") String pspOrderId,
            @Param("pspPaymentId") String pspPaymentId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.ACCEPTED,
                o.acceptedAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.restaurantId = :restaurantId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.PAID
            """)
    int acceptIfPaid(
            @Param("id") UUID id,
            @Param("restaurantId") UUID restaurantId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.CANCELLED,
                o.rejectionReason = :reason,
                o.cancelledAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.restaurantId = :restaurantId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.PAID
            """)
    int rejectIfPaid(
            @Param("id") UUID id,
            @Param("restaurantId") UUID restaurantId,
            @Param("reason") String reason,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.PREPARING,
                o.preparingAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.restaurantId = :restaurantId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.ACCEPTED
            """)
    int markPreparingIfAccepted(
            @Param("id") UUID id,
            @Param("restaurantId") UUID restaurantId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.READY,
                o.readyAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.restaurantId = :restaurantId
              AND o.status = com.fooddelivery.order.domain.OrderStatus.PREPARING
            """)
    int markReadyIfPreparing(
            @Param("id") UUID id,
            @Param("restaurantId") UUID restaurantId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.CANCELLED,
                o.cancelledAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.customerUserId = :customerUserId
              AND o.status = :expectedStatus
            """)
    int cancelIfInStatus(
            @Param("id") UUID id,
            @Param("customerUserId") UUID customerUserId,
            @Param("expectedStatus") OrderStatus expectedStatus,
            @Param("now") Instant now
    );

    @EntityGraph(attributePaths = "items")
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdWithItems(@Param("id") UUID id);

    @EntityGraph(attributePaths = "items")
    @Query("SELECT o FROM Order o WHERE o.id IN :ids")
    List<Order> findAllByIdInWithItems(@Param("ids") java.util.Collection<UUID> ids);

    @Query("""
            SELECT o FROM Order o
            WHERE (:status IS NULL OR o.status = :status)
              AND (:restaurantId IS NULL OR o.restaurantId = :restaurantId)
              AND o.createdAt >= :from
              AND o.createdAt <= :to
            """)
    Page<Order> findForAdmin(
            @Param("status") OrderStatus status,
            @Param("restaurantId") UUID restaurantId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.status = com.fooddelivery.order.domain.OrderStatus.CANCELLED,
                o.rejectionReason = :reason,
                o.cancelledAt = :now,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.status = :expectedStatus
            """)
    int forceCancelIfInStatus(
            @Param("id") UUID id,
            @Param("expectedStatus") OrderStatus expectedStatus,
            @Param("reason") String reason,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.deliveryPartnerId = NULL,
                o.updatedAt = :now
            WHERE o.id = :id
              AND o.status = com.fooddelivery.order.domain.OrderStatus.READY
              AND o.deliveryPartnerId = :driverUserId
            """)
    int releaseDriverIfReadyAndAssigned(
            @Param("id") UUID id,
            @Param("driverUserId") UUID driverUserId,
            @Param("now") Instant now
    );

    @Query("""
            SELECT o.status, COUNT(o) FROM Order o
            WHERE o.createdAt >= :from AND o.createdAt <= :to
            GROUP BY o.status
            """)
    List<Object[]> countByStatusInRange(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            SELECT COALESCE(SUM(o.totalAmountInCents), 0) FROM Order o
            WHERE o.paidAt IS NOT NULL
              AND o.status <> com.fooddelivery.order.domain.OrderStatus.CANCELLED
              AND o.createdAt >= :from
              AND o.createdAt <= :to
            """)
    long sumGmvInRange(@Param("from") Instant from, @Param("to") Instant to);
}

