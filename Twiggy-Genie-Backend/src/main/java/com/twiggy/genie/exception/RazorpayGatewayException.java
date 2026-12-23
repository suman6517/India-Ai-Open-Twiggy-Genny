package com.twiggy.genie.exception;

public class RazorpayGatewayException extends RuntimeException {

    public RazorpayGatewayException(String message) {
        super(message);
    }

    public RazorpayGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
