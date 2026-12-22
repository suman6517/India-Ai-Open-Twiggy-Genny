package com.twiggy.genie.exception;

/**
 * Raised when registration targets an email that already exists.
 */
public class DuplicateEmailException extends RuntimeException {

    public DuplicateEmailException() {
        super("An account with this email already exists");
    }
}
