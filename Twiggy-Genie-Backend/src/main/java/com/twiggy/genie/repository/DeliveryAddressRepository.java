package com.twiggy.genie.repository;

import com.twiggy.genie.entity.DeliveryAddress;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryAddressRepository extends JpaRepository<DeliveryAddress, UUID> {

    List<DeliveryAddress> findByUserIdAndIsActiveTrue(UUID userId);

    Optional<DeliveryAddress> findByUserIdAndIsDefaultTrueAndIsActiveTrue(UUID userId);

    Optional<DeliveryAddress> findByIdAndUserIdAndIsActiveTrue(UUID id, UUID userId);

    /**
     * Locks every active address for a user in a stable order. Used only for
     * default-address changes so concurrent requests serialize per customer.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from DeliveryAddress a
            where a.user.id = :userId and a.isActive = true
            order by a.id
            """)
    List<DeliveryAddress> findActiveByUserIdForUpdate(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from DeliveryAddress a
            where a.id = :id and a.user.id = :userId and a.isActive = true
            """)
    Optional<DeliveryAddress> findActiveByIdAndUserIdForUpdate(
            @Param("id") UUID id,
            @Param("userId") UUID userId);

    /**
     * Serializes all address mutations for one user. The app_users row always
     * exists, unlike an empty address set, so it also covers concurrent first
     * inserts. This is a coordination lock only; no account state is read or
     * modified. Native SQL is used to avoid changing auth-owned repositories.
     */
    @Query(value = "select id from app_users where id = :userId for update", nativeQuery = true)
    Optional<UUID> lockUserForAddressMutation(@Param("userId") UUID userId);
}
