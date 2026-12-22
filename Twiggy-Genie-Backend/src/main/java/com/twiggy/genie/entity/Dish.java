package com.twiggy.genie.entity;

import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.AllergenConverter;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.enums.VegTypeConverter;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "dishes")
public class Dish {

    @Id
    @Column(name = "id", length = 10)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restaurant_id", nullable = false)
    private Restaurant restaurant;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Convert(converter = VegTypeConverter.class)
    @Column(name = "veg_type", nullable = false, length = 10)
    private VegType vegType;

    @Column(name = "jain_friendly", nullable = false)
    private boolean jainFriendly;

    @Column(name = "spice_level", nullable = false)
    private short spiceLevel;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "prep_minutes", nullable = false)
    private short prepMinutes;

    @Column(name = "rating", nullable = false, precision = 2, scale = 1)
    private BigDecimal rating;

    @Column(name = "is_available", nullable = false)
    private boolean isAvailable;

    @Column(name = "source_updated_at")
    private Instant sourceUpdatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "dish_allergens", joinColumns = @JoinColumn(name = "dish_id", nullable = false))
    @Convert(converter = AllergenConverter.class)
    @Column(name = "allergen", nullable = false, length = 30)
    private Set<Allergen> allergens = new HashSet<>();

    public Dish(String id,
                Restaurant restaurant,
                String name,
                VegType vegType,
                boolean jainFriendly,
                short spiceLevel,
                BigDecimal price,
                short prepMinutes,
                BigDecimal rating,
                boolean isAvailable,
                Instant sourceUpdatedAt,
                Instant createdAt,
                Instant updatedAt) {
        this.id = id;
        this.restaurant = restaurant;
        this.name = name;
        this.vegType = vegType;
        this.jainFriendly = jainFriendly;
        this.spiceLevel = spiceLevel;
        this.price = price;
        this.prepMinutes = prepMinutes;
        this.rating = rating;
        this.isAvailable = isAvailable;
        this.sourceUpdatedAt = sourceUpdatedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireAssignedId(id, "Dish");
        EntityLifecycleValidator.requireNonNull(restaurant, "Dish", "restaurant");
        EntityLifecycleValidator.requireNonNull(name, "Dish", "name");
        EntityLifecycleValidator.requireNonNull(vegType, "Dish", "vegType");
        EntityLifecycleValidator.requireNonNull(price, "Dish", "price");
        EntityLifecycleValidator.requireNonNull(rating, "Dish", "rating");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "Dish");
    }

    public void addAllergen(Allergen allergen) {
        this.allergens.add(allergen);
    }
}
