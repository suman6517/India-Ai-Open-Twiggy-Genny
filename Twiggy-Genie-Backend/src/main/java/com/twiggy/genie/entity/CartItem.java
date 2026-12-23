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

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "cart_items")
public class CartItem {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dish_id", nullable = false)
    private Dish dish;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit_price_snapshot", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CartItem(UUID id,
                    Cart cart,
                    Dish dish,
                    int quantity,
                    BigDecimal unitPriceSnapshot,
                    Instant createdAt,
                    Instant updatedAt) {
        this.id = id;
        this.cart = cart;
        this.dish = dish;
        this.quantity = quantity;
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "CartItem");
        EntityLifecycleValidator.requireNonNull(cart, "CartItem", "cart");
        EntityLifecycleValidator.requireNonNull(dish, "CartItem", "dish");
        EntityLifecycleValidator.requireNonNull(unitPriceSnapshot, "CartItem", "unitPriceSnapshot");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "CartItem");
    }

    public void updateQuantity(int quantity, Instant updatedAt) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("CartItem quantity must be positive");
        }
        this.quantity = quantity;
        this.updatedAt = updatedAt;
    }

    public void updateUnitPriceSnapshot(BigDecimal unitPriceSnapshot) {
        this.unitPriceSnapshot = unitPriceSnapshot;
    }

    public void updateUnitPriceSnapshot(BigDecimal unitPriceSnapshot, Instant updatedAt) {
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.updatedAt = updatedAt;
    }
}
