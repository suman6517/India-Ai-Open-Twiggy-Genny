package com.twiggy.genie.refund.dto.response;

import com.twiggy.genie.enums.RefundStatus;
import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID refundId,
        UUID paymentAttemptId,
        UUID checkoutId,
        UUID orderId,
        String razorpayRefundId,
        long amount,
        String currency,
        RefundStatus status,
        String reason,
        Instant createdAt,
        Instant updatedAt) {
}
