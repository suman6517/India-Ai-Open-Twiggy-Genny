package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.enums.OrderStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, UUID> {

    Page<CustomerOrder> findByUserId(UUID userId, Pageable pageable);

    Optional<CustomerOrder> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Ops/admin lookup. Must not be exposed to customer endpoints without an
     * ownership check.
     */
    Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);
}
