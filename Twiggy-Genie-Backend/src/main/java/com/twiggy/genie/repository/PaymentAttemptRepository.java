package com.twiggy.genie.repository;

import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * Atomically expires a batch of stale pending attempts. FOR UPDATE SKIP
     * LOCKED prevents multiple instances from processing the same row and
     * skips attempts currently being verified.
     */
    @Modifying
    @Query(value = """
            UPDATE payment_attempts
            SET status = 'FAILED',
                failure_reason = 'Payment attempt expired',
                updated_at = :now
            WHERE id IN (
                SELECT id FROM payment_attempts
                WHERE status = 'PENDING' AND created_at < :cutoff
                ORDER BY created_at
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            """, nativeQuery = true)
    int expirePendingBefore(
            @Param("cutoff") java.time.Instant cutoff,
            @Param("now") java.time.Instant now,
            @Param("batchSize") int batchSize);
}
