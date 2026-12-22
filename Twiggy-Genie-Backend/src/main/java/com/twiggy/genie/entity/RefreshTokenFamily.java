package com.twiggy.genie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "refresh_token_families")
public class RefreshTokenFamily {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason", length = 50)
    private String revokeReason;

    public RefreshTokenFamily(UUID id, AppUser user, Instant createdAt, Instant revokedAt, String revokeReason) {
        this.id = id;
        this.user = user;
        this.createdAt = createdAt;
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "RefreshTokenFamily");
        EntityLifecycleValidator.requireNonNull(user, "RefreshTokenFamily", "user");
        EntityLifecycleValidator.requireNonNull(createdAt, "RefreshTokenFamily", "createdAt");
    }

    public void revoke(Instant revokedAt, String revokeReason) {
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
    }
}
