package com.twiggy.genie.exception;

/**
 * Raised when an authenticated user tries to log out a token owned by another
 * account.
 */
public class RefreshTokenOwnershipException extends RuntimeException {

    public RefreshTokenOwnershipException() {
        super("Refresh token does not belong to the authenticated user");
    }
}
