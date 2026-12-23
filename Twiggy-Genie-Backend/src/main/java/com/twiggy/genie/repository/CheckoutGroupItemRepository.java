package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CheckoutGroupItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutGroupItemRepository extends JpaRepository<CheckoutGroupItem, UUID> {

    @EntityGraph(attributePaths = {"restaurant", "dish", "allergensSnapshot"})
    List<CheckoutGroupItem> findByCheckoutGroupIdOrderByRestaurantIdAscDishIdAsc(
            UUID checkoutGroupId);
}
