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
@Table(name = "delivery_addresses")
public class DeliveryAddress {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "label", length = 30)
    private String label;

    @Column(name = "line1", nullable = false, length = 200)
    private String line1;

    @Column(name = "line2", length = 200)
    private String line2;

    @Column(name = "city", nullable = false, length = 50)
    private String city;

    @Column(name = "state", length = 50)
    private String state;

    @Column(name = "postal_code", length = 10)
    private String postalCode;

    @Column(name = "lat", precision = 9, scale = 6)
    private BigDecimal lat;

    @Column(name = "lng", precision = 9, scale = 6)
    private BigDecimal lng;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public DeliveryAddress(UUID id,
                           AppUser user,
                           String label,
                           String line1,
                           String line2,
                           String city,
                           String state,
                           String postalCode,
                           BigDecimal lat,
                           BigDecimal lng,
                           String contactPhone,
                           boolean isDefault,
                           boolean isActive,
                           Instant createdAt,
                           Instant updatedAt) {
        this.id = id;
        this.user = user;
        this.label = label;
        this.line1 = line1;
        this.line2 = line2;
        this.city = city;
        this.state = state;
        this.postalCode = postalCode;
        this.lat = lat;
        this.lng = lng;
        this.contactPhone = contactPhone;
        this.isDefault = isDefault;
        this.isActive = isActive;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "DeliveryAddress");
        EntityLifecycleValidator.requireNonNull(user, "DeliveryAddress", "user");
        EntityLifecycleValidator.requireNonNull(line1, "DeliveryAddress", "line1");
        EntityLifecycleValidator.requireNonNull(city, "DeliveryAddress", "city");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "DeliveryAddress");
    }

    public void updateDetails(String label,
                              String line1,
                              String line2,
                              String city,
                              String state,
                              String postalCode,
                              BigDecimal lat,
                              BigDecimal lng,
                              String contactPhone,
                              Instant updatedAt) {
        if (line1 == null || city == null) {
            throw new IllegalArgumentException(
                    "DeliveryAddress requires line1 and city when updating details");
        }
        this.label = label;
        this.line1 = line1;
        this.line2 = line2;
        this.city = city;
        this.state = state;
        this.postalCode = postalCode;
        this.lat = lat;
        this.lng = lng;
        this.contactPhone = contactPhone;
        this.updatedAt = updatedAt;
    }

    public void markDefault(Instant updatedAt) {
        if (!isDefault) {
            isDefault = true;
            this.updatedAt = updatedAt;
        }
    }

    public void clearDefault(Instant updatedAt) {
        if (isDefault) {
            isDefault = false;
            this.updatedAt = updatedAt;
        }
    }

    public void deactivate(Instant updatedAt) {
        this.isActive = false;
        this.isDefault = false;
        this.updatedAt = updatedAt;
    }
}
