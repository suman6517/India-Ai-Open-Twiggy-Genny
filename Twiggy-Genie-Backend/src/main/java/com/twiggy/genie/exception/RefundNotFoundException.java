package com.twiggy.genie.exception;

public class RefundNotFoundException extends RuntimeException {

    public RefundNotFoundException() {
        super("Refund not found");
    }
}
