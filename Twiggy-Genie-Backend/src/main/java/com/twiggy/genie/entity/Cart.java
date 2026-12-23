package com.twiggy.genie.entity;

import com.twiggy.genie.enums.CartStatus;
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
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "carts")
public class Cart {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restaurant_id")
    private Restaurant restaurant;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CartStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private long version; // Hibernate-managed; never initialized by application code

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Cart(UUID id,
                AppUser user,
                Restaurant restaurant,
                CartStatus status,
                Instant createdAt,
                Instant updatedAt) {
        this.id = id;
        this.user = user;
        this.restaurant = restaurant;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "Cart");
        EntityLifecycleValidator.requireNonNull(user, "Cart", "user");
        EntityLifecycleValidator.requireNonNull(status, "Cart", "status");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "Cart");
    }

    public void assignRestaurant(Restaurant restaurant) {
        this.restaurant = restaurant;
    }

    public void clearRestaurant() {
        this.restaurant = null;
    }

    public void touch(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public void updateStatus(CartStatus status) {
        this.status = status;
    }
}
