package com.twiggy.genie.repository;

import com.twiggy.genie.entity.OrderItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    /**
     * Fetches the dish with the order items so order responses can map dish
     * details outside the repository transaction.
     */
    @EntityGraph(attributePaths = "dish")
    List<OrderItem> findByOrderId(UUID orderId);
}
