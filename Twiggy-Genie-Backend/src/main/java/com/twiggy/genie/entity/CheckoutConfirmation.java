package com.twiggy.genie.entity;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.entity.EntityLifecycleValidator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Server-side confirmation for a payment-free checkout preview. The raw token
 * is returned once to the caller; only its cryptographic hash is persisted.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "checkout_confirmations")
public class CheckoutConfirmation {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

    @Column(name = "cart_version", nullable = false)
    private long cartVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_address_id", nullable = false)
    private DeliveryAddress deliveryAddress;

    @Column(name = "confirmation_token_hash", nullable = false, length = 64)
    private String confirmationTokenHash;

    @Column(name = "currency", nullable = false, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "item_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal itemTotal;

    @Column(name = "delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "taxes", nullable = false, precision = 10, scale = 2)
    private BigDecimal taxes;

    @Column(name = "grand_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal grandTotal;

    @Column(name = "snapshot_hash", nullable = false, length = 64)
    private String snapshotHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "used_checkout_group_id")
    private CheckoutGroup usedCheckoutGroup;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CheckoutConfirmation(UUID id,
                                AppUser user,
                                Cart cart,
                                long cartVersion,
                                DeliveryAddress deliveryAddress,
                                String confirmationTokenHash,
                                String currency,
                                BigDecimal itemTotal,
                                BigDecimal deliveryFee,
                                BigDecimal taxes,
                                BigDecimal grandTotal,
                                String snapshotHash,
                                Instant expiresAt,
                                Instant createdAt,
                                Instant updatedAt) {
        this.id = id;
        this.user = user;
        this.cart = cart;
        this.cartVersion = cartVersion;
        this.deliveryAddress = deliveryAddress;
        this.confirmationTokenHash = confirmationTokenHash;
        this.currency = currency;
        this.itemTotal = itemTotal;
        this.deliveryFee = deliveryFee;
        this.taxes = taxes;
        this.grandTotal = grandTotal;
        this.snapshotHash = snapshotHash;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "CheckoutConfirmation");
        EntityLifecycleValidator.requireNonNull(user, "CheckoutConfirmation", "user");
        EntityLifecycleValidator.requireNonNull(cart, "CheckoutConfirmation", "cart");
        EntityLifecycleValidator.requireNonNull(deliveryAddress, "CheckoutConfirmation", "deliveryAddress");
        EntityLifecycleValidator.requireNonNull(confirmationTokenHash, "CheckoutConfirmation", "confirmationTokenHash");
        EntityLifecycleValidator.requireNonNull(currency, "CheckoutConfirmation", "currency");
        EntityLifecycleValidator.requireNonNull(itemTotal, "CheckoutConfirmation", "itemTotal");
        EntityLifecycleValidator.requireNonNull(deliveryFee, "CheckoutConfirmation", "deliveryFee");
        EntityLifecycleValidator.requireNonNull(taxes, "CheckoutConfirmation", "taxes");
        EntityLifecycleValidator.requireNonNull(grandTotal, "CheckoutConfirmation", "grandTotal");
        EntityLifecycleValidator.requireNonNull(snapshotHash, "CheckoutConfirmation", "snapshotHash");
        EntityLifecycleValidator.requireNonNull(expiresAt, "CheckoutConfirmation", "expiresAt");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "CheckoutConfirmation");
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void markUsed(CheckoutGroup checkoutGroup, Instant usedAt) {
        this.usedAt = usedAt;
        this.usedCheckoutGroup = checkoutGroup;
        this.updatedAt = usedAt;
    }
}
