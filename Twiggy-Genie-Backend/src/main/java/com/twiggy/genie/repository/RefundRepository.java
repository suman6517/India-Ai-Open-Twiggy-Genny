package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Refund;
import com.twiggy.genie.enums.RefundStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    Page<Refund> findByUserId(UUID userId, Pageable pageable);

    Optional<Refund> findByIdAndUserId(UUID id, UUID userId);

    List<Refund> findByCustomerOrderIdAndUserIdOrderByCreatedAtAscIdAsc(
            UUID customerOrderId, UUID userId);

    Optional<Refund> findByRazorpayRefundId(String razorpayRefundId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.razorpayRefundId = :razorpayRefundId")
    Optional<Refund> findByRazorpayRefundIdForUpdate(
            @Param("razorpayRefundId") String razorpayRefundId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select coalesce(sum(r.amount), 0)
            from Refund r
            where r.paymentAttempt.id = :paymentAttemptId and r.status in :statuses
            """)
    long sumAmountByPaymentAttemptAndStatusIn(
            @Param("paymentAttemptId") UUID paymentAttemptId,
            @Param("statuses") Collection<RefundStatus> statuses);
}
