package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, UUID> {

    Page<CustomerOrder> findByUserId(UUID userId, Pageable pageable);

    Optional<CustomerOrder> findByIdAndUserId(UUID id, UUID userId);

    @EntityGraph(attributePaths = "restaurant")
    Optional<CustomerOrder> findDetailByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id and o.user.id = :userId")
    Optional<CustomerOrder> findByIdAndUserIdForUpdate(
            @Param("id") UUID id,
            @Param("userId") UUID userId);

    @EntityGraph(attributePaths = "restaurant")
    List<CustomerOrder> findByCheckoutGroupIdOrderByCreatedAtAscIdAsc(UUID checkoutGroupId);

    @EntityGraph(attributePaths = "restaurant")
    List<CustomerOrder> findByCheckoutGroupIdInOrderByCreatedAtAscIdAsc(
            Collection<UUID> checkoutGroupIds);

    /**
     * Ops/admin lookup. Must not be exposed to customer endpoints without an
     * ownership check.
     */
    Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);
}
