package com.fooddelivery.payment.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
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
}
