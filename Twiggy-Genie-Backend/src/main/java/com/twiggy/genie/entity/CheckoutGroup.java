package com.twiggy.genie.entity;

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
 * Aggregate for one combined checkout. Each child {@link CustomerOrder}
 * represents a single restaurant order.
 *
 * <p>Totals are a placement snapshot and are not rewritten when a child order
 * is later cancelled. {@code cart} is null for groups backfilled from legacy
 * single-order rows.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "checkout_groups")
public class CheckoutGroup {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cart_id")
    private Cart cart;

    @Column(name = "cart_version", nullable = false)
    private long cartVersion;

    @Column(name = "item_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal itemTotal;

    @Column(name = "delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "taxes", nullable = false, precision = 10, scale = 2)
    private BigDecimal taxes;

    @Column(name = "grand_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal grandTotal;

    @Column(name = "currency", nullable = false, columnDefinition = "bpchar(3)")
    private String currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_address_id")
    private DeliveryAddress deliveryAddress;

    @Column(name = "delivery_label_snapshot", length = 30)
    private String deliveryLabelSnapshot;

    @Column(name = "delivery_line1_snapshot", length = 200)
    private String deliveryLine1Snapshot;

    @Column(name = "delivery_line2_snapshot", length = 200)
    private String deliveryLine2Snapshot;

    @Column(name = "delivery_city_snapshot", length = 50)
    private String deliveryCitySnapshot;

    @Column(name = "delivery_state_snapshot", length = 50)
    private String deliveryStateSnapshot;

    @Column(name = "delivery_postal_code_snapshot", length = 10)
    private String deliveryPostalCodeSnapshot;

    @Column(name = "delivery_lat_snapshot", precision = 9, scale = 6)
    private BigDecimal deliveryLatSnapshot;

    @Column(name = "delivery_lng_snapshot", precision = 9, scale = 6)
    private BigDecimal deliveryLngSnapshot;

    @Column(name = "delivery_contact_phone_snapshot", length = 20)
    private String deliveryContactPhoneSnapshot;

    @Column(name = "delivery_fee_per_restaurant", precision = 10, scale = 2)
    private BigDecimal deliveryFeePerRestaurant;

    @Column(name = "tax_rate", precision = 5, scale = 4)
    private BigDecimal taxRate;

    @Column(name = "orders_created_at")
    private Instant ordersCreatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CheckoutGroup(UUID id,
                         AppUser user,
                         Cart cart,
                         long cartVersion,
                         BigDecimal itemTotal,
                         BigDecimal deliveryFee,
                         BigDecimal taxes,
                         BigDecimal grandTotal,
                         String currency,
                         Instant createdAt,
                         Instant updatedAt) {
        this.id = id;
        this.user = user;
        this.cart = cart;
        this.cartVersion = cartVersion;
        this.itemTotal = itemTotal;
        this.deliveryFee = deliveryFee;
        this.taxes = taxes;
        this.grandTotal = grandTotal;
        this.currency = currency;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "CheckoutGroup");
        EntityLifecycleValidator.requireNonNull(user, "CheckoutGroup", "user");
        EntityLifecycleValidator.requireNonNull(itemTotal, "CheckoutGroup", "itemTotal");
        EntityLifecycleValidator.requireNonNull(deliveryFee, "CheckoutGroup", "deliveryFee");
        EntityLifecycleValidator.requireNonNull(taxes, "CheckoutGroup", "taxes");
        EntityLifecycleValidator.requireNonNull(grandTotal, "CheckoutGroup", "grandTotal");
        EntityLifecycleValidator.requireNonNull(currency, "CheckoutGroup", "currency");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "CheckoutGroup");
    }

    public void touch(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public void captureDeliveryAddress(DeliveryAddress address, Instant updatedAt) {
        this.deliveryAddress = address;
        this.deliveryLabelSnapshot = address.getLabel();
        this.deliveryLine1Snapshot = address.getLine1();
        this.deliveryLine2Snapshot = address.getLine2();
        this.deliveryCitySnapshot = address.getCity();
        this.deliveryStateSnapshot = address.getState();
        this.deliveryPostalCodeSnapshot = address.getPostalCode();
        this.deliveryLatSnapshot = address.getLat();
        this.deliveryLngSnapshot = address.getLng();
        this.deliveryContactPhoneSnapshot = address.getContactPhone();
        this.updatedAt = updatedAt;
    }

    public void capturePricing(BigDecimal deliveryFeePerRestaurant, BigDecimal taxRate) {
        this.deliveryFeePerRestaurant = deliveryFeePerRestaurant;
        this.taxRate = taxRate;
    }

    public void markOrdersCreated(Instant createdAt) {
        this.ordersCreatedAt = createdAt;
        this.updatedAt = createdAt;
    }
}
