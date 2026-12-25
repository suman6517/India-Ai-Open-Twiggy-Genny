package com.twiggy.genie.repository;

import com.twiggy.genie.entity.CheckoutConfirmation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CheckoutConfirmationRepository extends JpaRepository<CheckoutConfirmation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CheckoutConfirmation c where c.confirmationTokenHash = :tokenHash")
    Optional<CheckoutConfirmation> findByConfirmationTokenHashForUpdate(
            @Param("tokenHash") String tokenHash);
}
