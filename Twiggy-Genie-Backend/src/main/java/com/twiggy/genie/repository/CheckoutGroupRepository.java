package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CheckoutGroup;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CheckoutGroupRepository extends JpaRepository<CheckoutGroup, UUID> {

    Page<CheckoutGroup> findByUserId(UUID userId, Pageable pageable);

    Optional<CheckoutGroup> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByCartId(UUID cartId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from CheckoutGroup g where g.id = :id")
    Optional<CheckoutGroup> findByIdForUpdate(@Param("id") UUID id);
}
