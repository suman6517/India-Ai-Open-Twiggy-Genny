package com.twiggy.genie.exception;

/**
 * Raised after a rotated/consumed refresh token is replayed. The family has
 * already been revoked and committed by the time this reaches the controller.
 */
public class RefreshTokenReuseException extends RuntimeException {

    public RefreshTokenReuseException() {
        super("Invalid refresh token");
    }
}
