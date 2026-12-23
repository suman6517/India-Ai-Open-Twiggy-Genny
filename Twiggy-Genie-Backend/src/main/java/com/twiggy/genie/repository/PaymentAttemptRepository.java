package com.twiggy.genie.repository;

import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {

    Optional<PaymentAttempt> findByIdAndUserId(UUID id, UUID userId);

    Optional<PaymentAttempt> findByRazorpayOrderId(String razorpayOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentAttempt p where p.id = :id")
    Optional<PaymentAttempt> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentAttempt p where p.razorpayOrderId = :razorpayOrderId")
    Optional<PaymentAttempt> findByRazorpayOrderIdForUpdate(
            @Param("razorpayOrderId") String razorpayOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from PaymentAttempt p
            where p.checkoutGroup.id = :checkoutGroupId and p.status in :statuses
            """)
    Optional<PaymentAttempt> findByCheckoutGroupIdAndStatusInForUpdate(
            @Param("checkoutGroupId") UUID checkoutGroupId,
            @Param("statuses") Collection<PaymentStatus> statuses);
}
