package com.twiggy.genie.auth.dto;

/**
 * Refreshable evaluation session tokens. Shape matches the normal auth token
 * response so Genie can reuse the same refresh flow.
 */
public record EvalSessionResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn) {
}
