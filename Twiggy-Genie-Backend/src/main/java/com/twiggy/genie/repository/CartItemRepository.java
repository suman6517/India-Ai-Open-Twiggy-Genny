package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CartItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    @Query("""
            select ci from CartItem ci
            join fetch ci.dish d
            join fetch d.restaurant
            where ci.cart.id = :cartId
            order by ci.createdAt asc, ci.id asc
            """)
    List<CartItem> findByCartId(@Param("cartId") UUID cartId);

    @Query("""
            select ci from CartItem ci
            join fetch ci.dish d
            join fetch d.restaurant
            where ci.cart.id = :cartId and ci.dish.id = :dishId
            """)
    Optional<CartItem> findByCartIdAndDishId(@Param("cartId") UUID cartId, @Param("dishId") String dishId);

    @Query("""
            select ci from CartItem ci
            join fetch ci.dish d
            join fetch d.restaurant
            where ci.id = :itemId and ci.cart.id = :cartId
            """)
    Optional<CartItem> findByIdAndCartId(
            @Param("itemId") UUID itemId,
            @Param("cartId") UUID cartId);

    void deleteByCartId(UUID cartId);
}
