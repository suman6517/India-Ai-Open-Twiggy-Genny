package com.twiggy.genie.entity;

import com.twiggy.genie.enums.OrderStatus;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "customer_orders")
public class CustomerOrder {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "checkout_group_id", nullable = false)
    private CheckoutGroup checkoutGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restaurant_id", nullable = false)
    private Restaurant restaurant;

    @Column(name = "restaurant_name_snapshot", nullable = false, length = 120)
    private String restaurantNameSnapshot;

    @Column(name = "restaurant_city_snapshot", nullable = false, length = 50)
    private String restaurantCitySnapshot;

    @Column(name = "restaurant_cuisine_snapshot", nullable = false, length = 50)
    private String restaurantCuisineSnapshot;

    @Column(name = "restaurant_lat_snapshot", nullable = false, precision = 9, scale = 6)
    private BigDecimal restaurantLatSnapshot;

    @Column(name = "restaurant_lng_snapshot", nullable = false, precision = 9, scale = 6)
    private BigDecimal restaurantLngSnapshot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_address_id")
    private DeliveryAddress deliveryAddress;

    @Column(name = "delivery_label_snapshot", length = 30)
    private String deliveryLabelSnapshot;

    @Column(name = "delivery_line1_snapshot", nullable = false, length = 200)
    private String deliveryLine1Snapshot;

    @Column(name = "delivery_line2_snapshot", length = 200)
    private String deliveryLine2Snapshot;

    @Column(name = "delivery_city_snapshot", nullable = false, length = 50)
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

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    private PaymentStatus paymentStatus;

    @Column(name = "item_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal itemTotal;

    @Column(name = "delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "taxes", nullable = false, precision = 10, scale = 2)
    private BigDecimal taxes;

    @Column(name = "discount_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountTotal;

    @Column(name = "grand_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal grandTotal;

    @Column(name = "currency", nullable = false, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "special_instructions", columnDefinition = "TEXT")
    private String specialInstructions;

    @Getter(AccessLevel.NONE)
    @Column(name = "confirmation_id", nullable = false)
    private UUID confirmationId;

    @Column(name = "confirmation_expires_at", nullable = false)
    private Instant confirmationExpiresAt;

    @Column(name = "confirmation_used_at")
    private Instant confirmationUsedAt;

    @Column(name = "cart_version", nullable = false)
    private long cartVersion;

    @Column(name = "placed_at")
    private Instant placedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CustomerOrder(UUID id,
                         AppUser user,
                         Restaurant restaurant,
                         String restaurantNameSnapshot,
                         String restaurantCitySnapshot,
                         String restaurantCuisineSnapshot,
                         BigDecimal restaurantLatSnapshot,
                         BigDecimal restaurantLngSnapshot,
                         DeliveryAddress deliveryAddress,
                         String deliveryLabelSnapshot,
                         String deliveryLine1Snapshot,
                         String deliveryLine2Snapshot,
                         String deliveryCitySnapshot,
                         String deliveryStateSnapshot,
                         String deliveryPostalCodeSnapshot,
                         BigDecimal deliveryLatSnapshot,
                         BigDecimal deliveryLngSnapshot,
                         String deliveryContactPhoneSnapshot,
                         OrderStatus status,
                         PaymentStatus paymentStatus,
                         BigDecimal itemTotal,
                         BigDecimal deliveryFee,
                         BigDecimal taxes,
                         BigDecimal discountTotal,
                         BigDecimal grandTotal,
                         String currency,
                         String specialInstructions,
                         UUID confirmationId,
                         Instant confirmationExpiresAt,
                         Instant confirmationUsedAt,
                         long cartVersion,
                         Instant placedAt,
                         Instant cancelledAt,
                         String cancelReason,
                         Instant createdAt,
                         Instant updatedAt,
                         CheckoutGroup checkoutGroup) {
        this.id = id;
        this.user = user;
        this.restaurant = restaurant;
        this.restaurantNameSnapshot = restaurantNameSnapshot;
        this.restaurantCitySnapshot = restaurantCitySnapshot;
        this.restaurantCuisineSnapshot = restaurantCuisineSnapshot;
        this.restaurantLatSnapshot = restaurantLatSnapshot;
        this.restaurantLngSnapshot = restaurantLngSnapshot;
        this.deliveryAddress = deliveryAddress;
        this.deliveryLabelSnapshot = deliveryLabelSnapshot;
        this.deliveryLine1Snapshot = deliveryLine1Snapshot;
        this.deliveryLine2Snapshot = deliveryLine2Snapshot;
        this.deliveryCitySnapshot = deliveryCitySnapshot;
        this.deliveryStateSnapshot = deliveryStateSnapshot;
        this.deliveryPostalCodeSnapshot = deliveryPostalCodeSnapshot;
        this.deliveryLatSnapshot = deliveryLatSnapshot;
        this.deliveryLngSnapshot = deliveryLngSnapshot;
        this.deliveryContactPhoneSnapshot = deliveryContactPhoneSnapshot;
        this.status = status;
        this.paymentStatus = paymentStatus;
        this.itemTotal = itemTotal;
        this.deliveryFee = deliveryFee;
        this.taxes = taxes;
        this.discountTotal = discountTotal;
        this.grandTotal = grandTotal;
        this.currency = currency;
        this.specialInstructions = specialInstructions;
        this.confirmationId = confirmationId;
        this.confirmationExpiresAt = confirmationExpiresAt;
        this.confirmationUsedAt = confirmationUsedAt;
        this.cartVersion = cartVersion;
        this.placedAt = placedAt;
        this.cancelledAt = cancelledAt;
        this.cancelReason = cancelReason;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.checkoutGroup = checkoutGroup;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "CustomerOrder");
        EntityLifecycleValidator.requireNonNull(user, "CustomerOrder", "user");
        EntityLifecycleValidator.requireNonNull(checkoutGroup, "CustomerOrder", "checkoutGroup");
        EntityLifecycleValidator.requireNonNull(restaurant, "CustomerOrder", "restaurant");
        EntityLifecycleValidator.requireNonNull(restaurantNameSnapshot, "CustomerOrder", "restaurantNameSnapshot");
        EntityLifecycleValidator.requireNonNull(restaurantCitySnapshot, "CustomerOrder", "restaurantCitySnapshot");
        EntityLifecycleValidator.requireNonNull(restaurantCuisineSnapshot, "CustomerOrder", "restaurantCuisineSnapshot");
        EntityLifecycleValidator.requireNonNull(restaurantLatSnapshot, "CustomerOrder", "restaurantLatSnapshot");
        EntityLifecycleValidator.requireNonNull(restaurantLngSnapshot, "CustomerOrder", "restaurantLngSnapshot");
        EntityLifecycleValidator.requireNonNull(deliveryLine1Snapshot, "CustomerOrder", "deliveryLine1Snapshot");
        EntityLifecycleValidator.requireNonNull(deliveryCitySnapshot, "CustomerOrder", "deliveryCitySnapshot");
        EntityLifecycleValidator.requireNonNull(status, "CustomerOrder", "status");
        EntityLifecycleValidator.requireNonNull(paymentStatus, "CustomerOrder", "paymentStatus");
        EntityLifecycleValidator.requireNonNull(itemTotal, "CustomerOrder", "itemTotal");
        EntityLifecycleValidator.requireNonNull(deliveryFee, "CustomerOrder", "deliveryFee");
        EntityLifecycleValidator.requireNonNull(taxes, "CustomerOrder", "taxes");
        EntityLifecycleValidator.requireNonNull(discountTotal, "CustomerOrder", "discountTotal");
        EntityLifecycleValidator.requireNonNull(grandTotal, "CustomerOrder", "grandTotal");
        EntityLifecycleValidator.requireNonNull(currency, "CustomerOrder", "currency");
        EntityLifecycleValidator.requireNonNull(confirmationId, "CustomerOrder", "confirmationId");
        EntityLifecycleValidator.requireNonNull(confirmationExpiresAt, "CustomerOrder", "confirmationExpiresAt");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "CustomerOrder");
    }

    public boolean matchesConfirmationId(UUID candidateId) {
        return candidateId != null && confirmationId.equals(candidateId);
    }

    public void markConfirmationUsed(Instant usedAt) {
        this.confirmationUsedAt = usedAt;
    }

    public void updateStatus(OrderStatus status) {
        this.status = status;
    }

    public void updateStatus(OrderStatus status, Instant updatedAt) {
        this.status = status;
        this.updatedAt = updatedAt;
    }

    public void cancel(String reason, Instant cancelledAt) {
        this.status = OrderStatus.CANCELLED;
        this.cancelledAt = cancelledAt;
        this.cancelReason = reason;
        this.updatedAt = cancelledAt;
    }
}
