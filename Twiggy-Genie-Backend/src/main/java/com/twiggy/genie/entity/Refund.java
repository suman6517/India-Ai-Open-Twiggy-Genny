package com.twiggy.genie.entity;

import com.twiggy.genie.enums.RefundStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One refund request against a captured sandbox payment. A refund may target a
 * single restaurant order or the remaining checkout amount.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_attempt_id", nullable = false)
    private PaymentAttempt paymentAttempt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "checkout_group_id", nullable = false)
    private CheckoutGroup checkoutGroup;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_order_id")
    private CustomerOrder customerOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "razorpay_refund_id", length = 100)
    private String razorpayRefundId;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "currency", nullable = false, columnDefinition = "bpchar(3)")
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RefundStatus status;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Refund(UUID id,
                  PaymentAttempt paymentAttempt,
                  CheckoutGroup checkoutGroup,
                  CustomerOrder customerOrder,
                  AppUser user,
                  long amount,
                  String currency,
                  RefundStatus status,
                  String reason,
                  Instant createdAt,
                  Instant updatedAt) {
        this.id = id;
        this.paymentAttempt = paymentAttempt;
        this.checkoutGroup = checkoutGroup;
        this.customerOrder = customerOrder;
        this.user = user;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.reason = reason;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "Refund");
        EntityLifecycleValidator.requireNonNull(paymentAttempt, "Refund", "paymentAttempt");
        EntityLifecycleValidator.requireNonNull(checkoutGroup, "Refund", "checkoutGroup");
        EntityLifecycleValidator.requireNonNull(user, "Refund", "user");
        EntityLifecycleValidator.requireNonNull(currency, "Refund", "currency");
        EntityLifecycleValidator.requireNonNull(status, "Refund", "status");
        EntityLifecycleValidator.requireNonNull(reason, "Refund", "reason");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "Refund");
    }

    public void attachRazorpayRefundId(String refundId, Instant updatedAt) {
        if (this.razorpayRefundId != null && !this.razorpayRefundId.equals(refundId)) {
            throw new IllegalStateException("Refund already has a Razorpay identifier");
        }
        this.razorpayRefundId = refundId;
        this.updatedAt = updatedAt;
    }

    public void applyStatus(RefundStatus newStatus, String failureReason, Instant updatedAt) {
        if (status == RefundStatus.PROCESSED && newStatus != RefundStatus.PROCESSED) {
            return;
        }
        if (newStatus == RefundStatus.PENDING && status != RefundStatus.PENDING) {
            return;
        }
        if (newStatus == RefundStatus.FAILED && status == RefundStatus.PROCESSED) {
            return;
        }
        this.status = newStatus;
        if (newStatus == RefundStatus.FAILED) {
            this.failureReason = failureReason == null || failureReason.length() <= 255
                    ? failureReason
                    : failureReason.substring(0, 255);
        } else {
            this.failureReason = null;
        }
        this.updatedAt = updatedAt;
    }

    public void recordFailureReason(String failureReason, Instant updatedAt) {
        this.failureReason = failureReason == null || failureReason.length() <= 255
                ? failureReason
                : failureReason.substring(0, 255);
        this.updatedAt = updatedAt;
    }
}
