package com.twiggy.genie.exception;

/**
 * Business-rule violation for cart operations, such as a restaurant mismatch,
 * closed restaurant, unavailable dish, dietary/allergen conflict or budget
 * overflow.
 */
public class CartBusinessException extends RuntimeException {

    public CartBusinessException(String message) {
        super(message);
    }
}
