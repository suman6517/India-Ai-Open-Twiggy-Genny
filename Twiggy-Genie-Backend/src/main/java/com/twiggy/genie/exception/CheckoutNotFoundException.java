package com.twiggy.genie.exception;

public class CheckoutNotFoundException extends RuntimeException {

    public CheckoutNotFoundException() {
        super("Checkout not found");
    }
}
