package com.twiggy.genie.exception;

/**
 * Refund API failure. {@code uncertain} is true when Razorpay may have accepted
 * the refund despite the client error (timeout or server error), so the local
 * refund must not be blindly retried.
 */
public class RazorpayRefundException extends RazorpayGatewayException {

    private final boolean uncertain;

    public RazorpayRefundException(String message, boolean uncertain, Throwable cause) {
        super(message, cause);
        this.uncertain = uncertain;
    }

    public boolean isUncertain() {
        return uncertain;
    }
}
