package com.twiggy.genie.exception;

/**
 * Raised for disabled or locked accounts. The response deliberately does not
 * distinguish the two states.
 */
public class AccountUnavailableException extends RuntimeException {

    public AccountUnavailableException() {
        super("Account is not available");
    }
}
