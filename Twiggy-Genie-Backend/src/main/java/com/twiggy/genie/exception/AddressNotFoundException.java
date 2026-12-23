package com.twiggy.genie.exception;

/**
 * Used for both nonexistent and inaccessible addresses so ownership cannot be
 * probed across customers.
 */
public class AddressNotFoundException extends RuntimeException {

    public AddressNotFoundException() {
        super("Address not found");
    }
}
