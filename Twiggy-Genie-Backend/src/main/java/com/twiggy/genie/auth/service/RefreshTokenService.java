package com.twiggy.genie.auth.service;

import com.twiggy.genie.auth.dto.RefreshResponse;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.RefreshToken;
import com.twiggy.genie.entity.RefreshTokenFamily;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.exception.AccountUnavailableException;
import com.twiggy.genie.exception.InvalidRefreshTokenException;
import com.twiggy.genie.exception.RefreshTokenOwnershipException;
import com.twiggy.genie.repository.RefreshTokenFamilyRepository;
import com.twiggy.genie.repository.RefreshTokenRepository;
import com.twiggy.genie.security.JwtProperties;
import com.twiggy.genie.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues, rotates and revokes opaque refresh tokens.
 *
 * <p>Only SHA-256 hashes are persisted. Rotation is serialized per token family
 * with a pessimistic lock on the family row; the token row is locked and
 * re-read afterwards. A detected replay revokes the whole family and returns a
 * failure outcome instead of throwing, so the revocation is committed before
 * the controller produces the 401 response.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int REFRESH_TOKEN_BYTES = 32; // 256 bits
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String ROTATED_REASON = "ROTATED";
    private static final String REUSE_REASON = "REUSE_DETECTED";
    private static final String LOGOUT_REASON = "LOGOUT";

    private final RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties properties;
    private final JwtService jwtService;

    @Transactional
    public IssuedRefreshToken issueForNewSession(AppUser user) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.refreshTokenExpiration());

        RefreshTokenFamily family = new RefreshTokenFamily(
                UUID.randomUUID(), user, issuedAt, null, null);
        // Flush the family first so the refresh-token foreign key always has a
        // target, regardless of Hibernate's insert ordering.
        refreshTokenFamilyRepository.saveAndFlush(family);

        String rawToken = generateRawToken();
        RefreshToken refreshToken = new RefreshToken(
                UUID.randomUUID(),
                family,
                user,
                sha256Hex(rawToken),
                UUID.randomUUID().toString(),
                null,
                null,
                issuedAt,
                expiresAt,
                null,
                null,
                null,
                null,
                null);
        refreshTokenRepository.saveAndFlush(refreshToken);

        return new IssuedRefreshToken(rawToken, expiresAt);
    }

    /**
     * Rotates a refresh token. Returns {@link RefreshOutcome.ReuseDetected}
     * after revoking the family when a consumed/revoked token is presented.
     */
    @Transactional
    public RefreshOutcome rotate(String rawToken) {
        String tokenHash = sha256Hex(rawToken);
        LockedToken locked = lockToken(tokenHash);
        RefreshTokenFamily family = locked.family();
        RefreshToken token = locked.token();
        Instant now = Instant.now();

        if (token.getRevokedAt() != null || token.getUsedAt() != null) {
            revokeFamilyAndActiveTokens(family, now, REUSE_REASON);
            return new RefreshOutcome.ReuseDetected();
        }
        if (family.getRevokedAt() != null
                || !token.getExpiresAt().isAfter(now)
                || !token.getUser().getId().equals(family.getUser().getId())) {
            throw new InvalidRefreshTokenException();
        }

        AppUser user = token.getUser();
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountUnavailableException();
        }

        String newRawToken = generateRawToken();
        RefreshToken replacement = new RefreshToken(
                UUID.randomUUID(),
                family,
                user,
                sha256Hex(newRawToken),
                UUID.randomUUID().toString(),
                token,
                null,
                now,
                now.plus(properties.refreshTokenExpiration()),
                null,
                null,
                null,
                null,
                null);
        // Persist the replacement before linking it from the old token so the
        // self-referencing FK always has a target.
        refreshTokenRepository.saveAndFlush(replacement);

        token.markUsed(now);
        token.revoke(now, ROTATED_REASON);
        token.markReplacedBy(replacement);

        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);
        return new RefreshOutcome.Success(new RefreshResponse(
                accessToken.token(),
                newRawToken,
                "Bearer",
                accessToken.expiresInSeconds()));
    }

    /**
     * Revokes the refresh-token family that owns the supplied token. The
     * operation is idempotent for repeated logout requests and never touches
     * other login sessions of the same user.
     */
    @Transactional
    public void logout(String rawToken, UUID authenticatedUserId) {
        String tokenHash = sha256Hex(rawToken);
        LockedToken locked = lockToken(tokenHash);
        RefreshTokenFamily family = locked.family();
        RefreshToken token = locked.token();

        if (!token.getUser().getId().equals(authenticatedUserId)
                || !family.getUser().getId().equals(authenticatedUserId)) {
            throw new RefreshTokenOwnershipException();
        }
        revokeFamilyAndActiveTokens(family, Instant.now(), LOGOUT_REASON);
    }

    /**
     * Locks the family first, then the token. Every refresh/logout operation
     * follows this order, which serializes a family without risking lock-order
     * deadlocks. The token is loaded only after the family lock, so its state is
     * fresh even when a competing transaction rotated it while we waited.
     */
    private LockedToken lockToken(String tokenHash) {
        UUID familyId = refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)
                .orElseThrow(InvalidRefreshTokenException::new);
        RefreshTokenFamily family = refreshTokenFamilyRepository.findByIdForUpdate(familyId)
                .orElseThrow(InvalidRefreshTokenException::new);
        RefreshToken token = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(InvalidRefreshTokenException::new);
        return new LockedToken(family, token);
    }

    private void revokeFamilyAndActiveTokens(RefreshTokenFamily family, Instant now, String reason) {
        if (family.getRevokedAt() == null) {
            family.revoke(now, reason);
        }
        for (RefreshToken token : refreshTokenRepository.findByFamilyIdForUpdate(family.getId())) {
            if (token.getRevokedAt() == null) {
                token.revoke(now, reason);
            }
        }
    }

    private static String generateRawToken() {
        byte[] randomBytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private record LockedToken(RefreshTokenFamily family, RefreshToken token) {
    }

    public sealed interface RefreshOutcome
            permits RefreshOutcome.Success, RefreshOutcome.ReuseDetected {

        record Success(RefreshResponse response) implements RefreshOutcome {
        }

        record ReuseDetected() implements RefreshOutcome {
        }
    }

    public record IssuedRefreshToken(String token, Instant expiresAt) {
    }
}
