package com.twiggy.genie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "family_id", nullable = false)
    private RefreshTokenFamily family;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Getter(AccessLevel.NONE)
    @Column(name = "token_hash", nullable = false, length = 128)
    private String tokenHash;

    @Getter(AccessLevel.NONE)
    @Column(name = "jti", nullable = false, length = 64)
    private String jti;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_token_id")
    private RefreshToken parentToken;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replaced_by_token_id")
    private RefreshToken replacedByToken;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason", length = 50)
    private String revokeReason;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    public RefreshToken(UUID id,
                        RefreshTokenFamily family,
                        AppUser user,
                        String tokenHash,
                        String jti,
                        RefreshToken parentToken,
                        RefreshToken replacedByToken,
                        Instant issuedAt,
                        Instant expiresAt,
                        Instant usedAt,
                        Instant revokedAt,
                        String revokeReason,
                        String userAgent,
                        String ipAddress) {
        this.id = id;
        this.family = family;
        this.user = user;
        this.tokenHash = tokenHash;
        this.jti = jti;
        this.parentToken = parentToken;
        this.replacedByToken = replacedByToken;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
        this.usedAt = usedAt;
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
        this.userAgent = userAgent;
        this.ipAddress = ipAddress;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "RefreshToken");
        EntityLifecycleValidator.requireNonNull(family, "RefreshToken", "family");
        EntityLifecycleValidator.requireNonNull(user, "RefreshToken", "user");
        EntityLifecycleValidator.requireNonNull(tokenHash, "RefreshToken", "tokenHash");
        EntityLifecycleValidator.requireNonNull(jti, "RefreshToken", "jti");
        EntityLifecycleValidator.requireNonNull(issuedAt, "RefreshToken", "issuedAt");
        EntityLifecycleValidator.requireNonNull(expiresAt, "RefreshToken", "expiresAt");
    }

    public boolean matchesTokenHash(String candidateHash) {
        return candidateHash != null && MessageDigest.isEqual(
                tokenHash.getBytes(StandardCharsets.UTF_8),
                candidateHash.getBytes(StandardCharsets.UTF_8));
    }

    public boolean matchesJti(String candidateJti) {
        return candidateJti != null && MessageDigest.isEqual(
                jti.getBytes(StandardCharsets.UTF_8),
                candidateJti.getBytes(StandardCharsets.UTF_8));
    }

    public void markUsed(Instant usedAt) {
        this.usedAt = usedAt;
    }

    public void markReplacedBy(RefreshToken replacement) {
        this.replacedByToken = replacement;
    }

    public void revoke(Instant revokedAt, String revokeReason) {
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
    }
}
