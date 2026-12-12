package com.fooddelivery.payment.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.payment.domain.Refund;
import com.fooddelivery.payment.domain.RefundStatus;

@Repository
public interface RefundRepository extends JpaRepository<Refund, UUID> {

    Optional<Refund> findByOrderId(UUID orderId);

    List<Refund> findByStatusInAndAttemptsLessThanOrderByUpdatedAtAsc(
            Collection<RefundStatus> statuses,
            int maxAttempts
    );

    @Query("""
            SELECT COALESCE(SUM(r.amountInCents), 0)
            FROM Refund r
            WHERE r.status = com.fooddelivery.payment.domain.RefundStatus.PROCESSED
              AND r.createdAt >= :from
              AND r.createdAt <= :to
            """)
    long sumProcessedAmountInRange(@Param("from") Instant from, @Param("to") Instant to);
}
