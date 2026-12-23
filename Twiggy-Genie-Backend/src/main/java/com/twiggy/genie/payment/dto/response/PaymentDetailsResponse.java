package com.twiggy.genie.payment.dto.response;

import com.twiggy.genie.enums.PaymentStatus;
import java.time.Instant;
import java.util.UUID;

public record PaymentDetailsResponse(
        UUID paymentId,
        UUID checkoutId,
        String razorpayOrderId,
        long amount,
        String currency,
        PaymentStatus status,
        Instant createdAt,
        Instant updatedAt) {
}
