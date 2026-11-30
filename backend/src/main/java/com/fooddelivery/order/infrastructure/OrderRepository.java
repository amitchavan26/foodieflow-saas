package com.fooddelivery.order.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.fooddelivery.order.domain.Order;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "items")
    Page<Order> findByCustomerUserIdOrderByCreatedAtDesc(UUID customerUserId, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndCustomerUserId(UUID id, UUID customerUserId);

    Optional<Order> findByPspOrderId(String pspOrderId);
}

