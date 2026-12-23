package com.twiggy.genie.entity;

import com.twiggy.genie.enums.DietType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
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
@Table(name = "user_profiles")
public class UserProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Enumerated(EnumType.STRING)
    @Column(name = "diet_type", length = 20)
    private DietType dietType;

    @Column(name = "city", length = 50)
    private String city;

    @Column(name = "budget_limit", precision = 10, scale = 2)
    private BigDecimal budgetLimit;

    @Column(name = "confirmation_threshold", nullable = false, precision = 10, scale = 2)
    private BigDecimal confirmationThreshold;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UserProfile(AppUser user,
                       DietType dietType,
                       String city,
                       BigDecimal budgetLimit,
                       BigDecimal confirmationThreshold,
                       Instant createdAt,
                       Instant updatedAt) {
        this.user = user;
        this.dietType = dietType;
        this.city = city;
        this.budgetLimit = budgetLimit;
        this.confirmationThreshold = confirmationThreshold;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireNonNull(user, "UserProfile", "user");
        EntityLifecycleValidator.requireNonNull(confirmationThreshold, "UserProfile", "confirmationThreshold");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "UserProfile");
    }

    /**
     * Updates food-preference fields only. Identity, credentials and account
     * state live on {@link AppUser} and are intentionally not touched here.
     */
    public void updatePreferences(DietType dietType,
                                  String city,
                                  BigDecimal budgetLimit,
                                  BigDecimal confirmationThreshold,
                                  Instant updatedAt) {
        if (confirmationThreshold == null) {
            throw new IllegalArgumentException(
                    "UserProfile requires confirmationThreshold when updating preferences");
        }
        this.dietType = dietType;
        this.city = city;
        this.budgetLimit = budgetLimit;
        this.confirmationThreshold = confirmationThreshold;
        this.updatedAt = updatedAt;
    }
}
