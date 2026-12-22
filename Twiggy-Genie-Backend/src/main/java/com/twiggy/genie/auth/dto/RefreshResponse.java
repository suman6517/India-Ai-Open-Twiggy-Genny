package com.twiggy.genie.auth.dto;

/**
 * Rotated token pair. Internal hashes, JTIs and database identifiers are never
 * included.
 */
public record RefreshResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn) {
}
