package com.twiggy.genie.exception;

/**
 * Raised when registration input passes bean validation but is still unsafe,
 * for example a password that exceeds BCrypt's 72-byte input limit.
 */
public class InvalidRegistrationException extends RuntimeException {

    public InvalidRegistrationException(String message) {
        super(message);
    }
}
