package com.twiggy.genie.exception;

/**
 * Generic authentication failure. The same response is used for unknown
 * emails and incorrect passwords to avoid account enumeration.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
