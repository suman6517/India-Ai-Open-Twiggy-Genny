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
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Immutable checkout-time snapshot of one cart item. Used to create restaurant
 * orders only after payment succeeds.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "checkout_group_items")
public class CheckoutGroupItem {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "checkout_group_id", nullable = false)
    private CheckoutGroup checkoutGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restaurant_id", nullable = false)
    private Restaurant restaurant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dish_id", nullable = false)
    private Dish dish;

    @Column(name = "dish_name_snapshot", nullable = false, length = 150)
    private String dishNameSnapshot;

    @Convert(converter = VegTypeConverter.class)
    @Column(name = "veg_type_snapshot", nullable = false, length = 10)
    private VegType vegTypeSnapshot;

    @Column(name = "jain_friendly_snapshot", nullable = false)
    private boolean jainFriendlySnapshot;

    @Column(name = "spice_level_snapshot", nullable = false)
    private short spiceLevelSnapshot;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "line_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "checkout_group_item_allergens",
            joinColumns = @JoinColumn(name = "checkout_group_item_id", nullable = false))
    @Convert(converter = AllergenConverter.class)
    @Column(name = "allergen", nullable = false, length = 30)
    private Set<Allergen> allergensSnapshot = new HashSet<>();

    public CheckoutGroupItem(UUID id,
                             CheckoutGroup checkoutGroup,
                             Restaurant restaurant,
                             Dish dish,
                             String dishNameSnapshot,
                             VegType vegTypeSnapshot,
                             boolean jainFriendlySnapshot,
                             short spiceLevelSnapshot,
                             BigDecimal unitPrice,
                             int quantity,
                             BigDecimal lineTotal,
                             Instant createdAt) {
        this.id = id;
        this.checkoutGroup = checkoutGroup;
        this.restaurant = restaurant;
        this.dish = dish;
        this.dishNameSnapshot = dishNameSnapshot;
        this.vegTypeSnapshot = vegTypeSnapshot;
        this.jainFriendlySnapshot = jainFriendlySnapshot;
        this.spiceLevelSnapshot = spiceLevelSnapshot;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.lineTotal = lineTotal;
        this.createdAt = createdAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "CheckoutGroupItem");
        EntityLifecycleValidator.requireNonNull(checkoutGroup, "CheckoutGroupItem", "checkoutGroup");
        EntityLifecycleValidator.requireNonNull(restaurant, "CheckoutGroupItem", "restaurant");
        EntityLifecycleValidator.requireNonNull(dish, "CheckoutGroupItem", "dish");
        EntityLifecycleValidator.requireNonNull(dishNameSnapshot, "CheckoutGroupItem", "dishNameSnapshot");
        EntityLifecycleValidator.requireNonNull(vegTypeSnapshot, "CheckoutGroupItem", "vegTypeSnapshot");
        EntityLifecycleValidator.requireNonNull(unitPrice, "CheckoutGroupItem", "unitPrice");
        EntityLifecycleValidator.requireNonNull(lineTotal, "CheckoutGroupItem", "lineTotal");
        EntityLifecycleValidator.requireNonNull(createdAt, "CheckoutGroupItem", "createdAt");
    }

    public void addAllergenSnapshot(Allergen allergen) {
        this.allergensSnapshot.add(allergen);
    }
}
