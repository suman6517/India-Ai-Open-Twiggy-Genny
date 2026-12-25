package com.twiggy.genie.entity;

import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.AllergenConverter;
import com.twiggy.genie.enums.UserRole;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Getter(AccessLevel.NONE)
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "phone", length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id", nullable = false))
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Set<UserRole> roles = new HashSet<>();

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "user_allergens", joinColumns = @JoinColumn(name = "user_id", nullable = false))
    @Convert(converter = AllergenConverter.class)
    @Column(name = "allergen", nullable = false, length = 30)
    private Set<Allergen> allergens = new HashSet<>();

    public AppUser(UUID id,
                   String email,
                   String passwordHash,
                   String displayName,
                   String phone,
                   AccountStatus status,
                   boolean emailVerified,
                   Instant createdAt,
                   Instant updatedAt) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.phone = phone;
        this.status = status;
        this.emailVerified = emailVerified;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "AppUser");
        EntityLifecycleValidator.requireNonNull(email, "AppUser", "email");
        EntityLifecycleValidator.requireNonNull(passwordHash, "AppUser", "passwordHash");
        EntityLifecycleValidator.requireNonNull(displayName, "AppUser", "displayName");
        EntityLifecycleValidator.requireNonNull(status, "AppUser", "status");
        EntityLifecycleValidator.requireTimestamps(createdAt, updatedAt, "AppUser");
    }

    public boolean verifyPassword(String rawPassword, PasswordEncoder passwordEncoder) {
        return passwordEncoder.matches(rawPassword, passwordHash);
    }

    public void addRole(UserRole role) {
        this.roles.add(role);
    }

    public void addAllergen(Allergen allergen) {
        this.allergens.add(allergen);
    }

    public void replaceAllergens(java.util.Collection<Allergen> newAllergens) {
        this.allergens.clear();
        if (newAllergens != null) {
            this.allergens.addAll(newAllergens);
        }
    }

    public void markEmailVerified() {
        this.emailVerified = true;
    }

    public void updateStatus(AccountStatus status) {
        this.status = status;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }
}
