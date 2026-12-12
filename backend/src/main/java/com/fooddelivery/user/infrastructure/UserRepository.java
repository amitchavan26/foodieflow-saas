package com.fooddelivery.user.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    long countByRoleAndStatusAndDeletedAtIsNull(User.UserRole role, UserStatus status);

    @Query("""
            SELECT u.role, COUNT(u) FROM User u
            WHERE u.deletedAt IS NULL
            GROUP BY u.role
            """)
    List<Object[]> countUsersByRole();

    @Query("""
            SELECT u FROM User u
            WHERE u.deletedAt IS NULL
              AND (:role IS NULL OR u.role = :role)
              AND (:status IS NULL OR u.status = :status)
              AND (:search IS NULL
                   OR LOWER(u.email) LIKE :search ESCAPE '\\'
                   OR LOWER(u.fullName) LIKE :search ESCAPE '\\')
            """)
    Page<User> findForAdmin(
            @Param("role") User.UserRole role,
            @Param("status") UserStatus status,
            @Param("search") String escapedLowerPattern,
            Pageable pageable
    );
}