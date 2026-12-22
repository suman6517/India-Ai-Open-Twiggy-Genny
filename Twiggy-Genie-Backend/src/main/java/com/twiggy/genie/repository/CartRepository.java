package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.enums.CartStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartRepository extends JpaRepository<Cart, UUID> {

    /**
     * Returns the most recent cart for the given user and status, or empty if none exists.
     *
     * <p>Only {@code ACTIVE} is guaranteed to be unique per user by the database
     * (partial unique index), so callers that need the active cart must pass
     * {@link CartStatus#ACTIVE}. Other statuses may have several carts, so a plain
     * {@code Optional} derived query would risk an {@code IncorrectResultSizeDataAccessException};
     * {@code findFirst} with a deterministic {@code created_at DESC, id DESC} order
     * always returns at most one row.
     */
    Optional<Cart> findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(UUID userId, CartStatus status);

    Optional<Cart> findByIdAndUserId(UUID id, UUID userId);
}
