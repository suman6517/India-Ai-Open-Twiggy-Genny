package com.twiggy.genie.auth.service;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.RefreshToken;
import com.twiggy.genie.entity.RefreshTokenFamily;
import com.twiggy.genie.repository.RefreshTokenFamilyRepository;
import com.twiggy.genie.repository.RefreshTokenRepository;
import com.twiggy.genie.security.JwtProperties;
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
 * Issues opaque refresh tokens. Only the SHA-256 hash is persisted; the raw
 * value is returned to the caller once and never stored or logged.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int REFRESH_TOKEN_BYTES = 32; // 256 bits
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties properties;

    @Transactional
    public IssuedRefreshToken issueForNewSession(AppUser user) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.refreshTokenExpiration());

        byte[] randomBytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);

        RefreshTokenFamily family = new RefreshTokenFamily(
                UUID.randomUUID(), user, issuedAt, null, null);
        // Flush the family first so the refresh-token foreign key always has a
        // target, regardless of Hibernate's insert ordering.
        refreshTokenFamilyRepository.saveAndFlush(family);

        RefreshToken refreshToken = new RefreshToken(
                UUID.randomUUID(),
                family,
                user,
                tokenHash,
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

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    public record IssuedRefreshToken(String token, Instant expiresAt) {
    }
}
