package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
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

    @Query("""
            select o from CustomerOrder o
            where o.restaurant.id = :restaurantId
              and (:status is null or o.status = :status)
            """)
    Page<CustomerOrder> findForRestaurant(
            @Param("restaurantId") String restaurantId,
            @Param("status") OrderStatus status,
            Pageable pageable);

    @EntityGraph(attributePaths = "restaurant")
    Optional<CustomerOrder> findDetailByIdAndRestaurantId(UUID id, String restaurantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from CustomerOrder o
            where o.id = :id and o.restaurant.id = :restaurantId
            """)
    Optional<CustomerOrder> findByIdAndRestaurantIdForUpdate(
            @Param("id") UUID id,
            @Param("restaurantId") String restaurantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select o.id from CustomerOrder o
            where o.status in :statuses and o.updatedAt <= :cutoff
            order by o.updatedAt asc, o.id asc
            """)
    List<UUID> findIdsForDeliverySimulation(
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("cutoff") Instant cutoff,
            Pageable pageable);

    /**
     * Ops/admin lookup. Must not be exposed to customer endpoints without an
     * ownership check.
     */
    Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);
}
