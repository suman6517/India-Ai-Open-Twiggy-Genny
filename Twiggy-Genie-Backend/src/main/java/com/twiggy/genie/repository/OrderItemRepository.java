package com.twiggy.genie.repository;

import com.twiggy.genie.entity.OrderItem;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    /**
     * Fetches the dish and allergen snapshots with the order items so order
     * responses can map outside the repository transaction.
     */
    @EntityGraph(attributePaths = {"dish", "allergensSnapshot"})
    List<OrderItem> findByOrderIdOrderByIdAsc(UUID orderId);

    @EntityGraph(attributePaths = {"dish", "allergensSnapshot"})
    List<OrderItem> findByOrderIdInOrderByIdAsc(Collection<UUID> orderIds);

    @Query("""
            select oi.order.id as orderId, sum(oi.quantity) as itemCount
            from OrderItem oi
            where oi.order.id in :orderIds
            group by oi.order.id
            """)
    List<OrderItemSummary> summarizeByOrderIds(@Param("orderIds") Collection<UUID> orderIds);

    interface OrderItemSummary {
        UUID getOrderId();

        long getItemCount();
    }
}
