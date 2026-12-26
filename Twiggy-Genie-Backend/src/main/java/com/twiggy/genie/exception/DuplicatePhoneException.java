package com.twiggy.genie.exception;

/**
 * Raised when registration targets a phone number that already exists.
 */
public class DuplicatePhoneException extends RuntimeException {

    public DuplicatePhoneException() {
        super("This phone number is already registered.");
    }
}
