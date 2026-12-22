package com.twiggy.genie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "restaurants")
public class Restaurant {

    @Id
    @Column(name = "id", length = 10)
    private String id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "city", nullable = false, length = 50)
    private String city;

    @Column(name = "cuisine", nullable = false, length = 50)
    private String cuisine;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal lat;

    @Column(name = "lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal lng;

    @Column(name = "rating", nullable = false, precision = 2, scale = 1)
    private BigDecimal rating;

    @Column(name = "open_hours", nullable = false, length = 20)
    private String openHours;

    @Column(name = "open_time", nullable = false)
    private LocalTime openTime;

    @Column(name = "close_time", nullable = false)
    private LocalTime closeTime;

    @Column(name = "closes_next_day", nullable = false)
    private boolean closesNextDay;

    @Column(name = "is_open", nullable = false)
    private boolean isOpen;

    @Column(name = "price_band", nullable = false)
    private short priceBand;

    @Column(name = "source_updated_at")
    private Instant sourceUpdatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Restaurant(String id,
                      String name,
                      String city,
                      String cuisine,
                      String description,
                      BigDecimal lat,
                      BigDecimal lng,
                      BigDecimal rating,
                      String openHours,
                      LocalTime openTime,
                      LocalTime closeTime,
                      boolean closesNextDay,
                      boolean isOpen,
                      short priceBand,
                      Instant sourceUpdatedAt,
                      Instant createdAt,
                      Instant updatedAt) {
        this.id = id;
        this.name = name;
        this.city = city;
        this.cuisine = cuisine;
        this.description = description;
        this.lat = lat;
        this.lng = lng;
        this.rating = rating;
        this.openHours = openHours;
        this.openTime = openTime;
        this.closeTime = closeTime;
        this.closesNextDay = closesNextDay;
        this.isOpen = isOpen;
        this.priceBand = priceBand;
        this.sourceUpdatedAt = sourceUpdatedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireAssignedId(id, "Restaurant");
        EntityLifecycleValidator.requireNonNull(name, "Restaurant", "name");
        EntityLifecycleValidator.requireNonNull(city, "Restaurant", "city");
        EntityLifecycleValidator.requireNonNull(cuisine, "Restaurant", "cuisine");
        EntityLifecycleValidator.requireNonNull(description, "Restaurant", "description");
        EntityLifecycleValidator.requireNonNull(lat, "Restaurant", "lat");
        EntityLifecycleValidator.requireNonNull(lng, "Restaurant", "lng");
        EntityLifecycleValidator.requireNonNull(rating, "Restaurant", "rating");
        EntityLifecycleValidator.requireNonNull(openHours, "Restaurant", "openHours");
        EntityLifecycleValidator.requireNonNull(openTime, "Restaurant", "openTime");
        EntityLifecycleValidator.requireNonNull(closeTime, "Restaurant", "closeTime");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "Restaurant");
    }
}
