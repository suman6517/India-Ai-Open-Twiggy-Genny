package com.twiggy.genie.exception;

public class CartConflictException extends RuntimeException {

    public CartConflictException(String message) {
        super(message);
    }
}
