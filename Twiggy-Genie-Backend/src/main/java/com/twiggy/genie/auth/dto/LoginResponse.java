package com.twiggy.genie.auth.dto;

/**
 * Login response containing the access JWT and the opaque refresh token.
 * Refresh-token hashes and JTIs are deliberately omitted.
 */
public record LoginResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn) {
}
