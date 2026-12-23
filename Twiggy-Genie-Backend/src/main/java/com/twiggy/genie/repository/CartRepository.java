package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.enums.CartStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
    @EntityGraph(attributePaths = "restaurant")
    Optional<Cart> findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(UUID userId, CartStatus status);

    Optional<Cart> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Serializes cart mutations for one user. The partial unique index still
     * protects the one-ACTIVE-cart invariant during first-cart creation.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cart c where c.user.id = :userId and c.status = :status")
    Optional<Cart> findByUserIdAndStatusForUpdate(
            @Param("userId") UUID userId,
            @Param("status") CartStatus status);

    /**
     * Serializes first-cart creation for one user. The app_users row always
     * exists, unlike an empty cart set. Coordination lock only; account state is
     * neither read nor modified.
     */
    @Query(value = "select id from app_users where id = :userId for update", nativeQuery = true)
    Optional<UUID> lockUserForCartMutation(@Param("userId") UUID userId);
}
