package com.twiggy.genie.exception;

/**
 * Generic refresh-token failure used for unknown, expired, revoked, replayed or
 * family-revoked tokens. The response deliberately does not distinguish them.
 */
public class InvalidRefreshTokenException extends RuntimeException {

    public InvalidRefreshTokenException() {
        super("Invalid refresh token");
    }
}
