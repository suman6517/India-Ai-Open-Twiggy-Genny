package com.twiggy.genie.payment.dto.response;

import java.util.UUID;

public record PaymentOrderResponse(
        UUID paymentId,
        String razorpayOrderId,
        String keyId,
        long amount,
        String currency,
        UUID checkoutId) {
}
