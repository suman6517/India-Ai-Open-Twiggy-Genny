package com.twiggy.genie.entity;

import com.twiggy.genie.enums.PaymentStatus;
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
 * One Razorpay sandbox payment attempt for a checkout group. The amount is
 * stored in paise and is always derived server-side from the checkout.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "payment_attempts")
public class PaymentAttempt {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "checkout_group_id", nullable = false)
    private CheckoutGroup checkoutGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "razorpay_order_id", length = 100)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 100)
    private String razorpayPaymentId;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "currency", nullable = false, columnDefinition = "bpchar(3)")
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public PaymentAttempt(UUID id,
                          CheckoutGroup checkoutGroup,
                          AppUser user,
                          long amount,
                          String currency,
                          PaymentStatus status,
                          Instant createdAt,
                          Instant updatedAt) {
        this.id = id;
        this.checkoutGroup = checkoutGroup;
        this.user = user;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "PaymentAttempt");
        EntityLifecycleValidator.requireNonNull(checkoutGroup, "PaymentAttempt", "checkoutGroup");
        EntityLifecycleValidator.requireNonNull(user, "PaymentAttempt", "user");
        EntityLifecycleValidator.requireNonNull(currency, "PaymentAttempt", "currency");
        EntityLifecycleValidator.requireNonNull(status, "PaymentAttempt", "status");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "PaymentAttempt");
    }

    public void attachRazorpayOrderId(String orderId, Instant updatedAt) {
        if (this.razorpayOrderId != null && !this.razorpayOrderId.equals(orderId)) {
            throw new IllegalStateException("Payment attempt already has a Razorpay order");
        }
        this.razorpayOrderId = orderId;
        this.updatedAt = updatedAt;
    }

    public void markPaid(String paymentId, Instant verifiedAt) {
        this.status = PaymentStatus.PAID;
        this.razorpayPaymentId = paymentId;
        this.verifiedAt = verifiedAt;
        this.failureReason = null;
        this.updatedAt = verifiedAt;
    }

    public void markFailed(String reason, Instant updatedAt) {
        if (status == PaymentStatus.PAID) {
            return;
        }
        this.status = PaymentStatus.FAILED;
        this.failureReason = reason == null || reason.length() <= 255
                ? reason
                : reason.substring(0, 255);
        this.updatedAt = updatedAt;
    }
}
