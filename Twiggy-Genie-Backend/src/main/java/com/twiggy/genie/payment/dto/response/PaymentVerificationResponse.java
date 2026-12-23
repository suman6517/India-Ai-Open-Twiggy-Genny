package com.twiggy.genie.payment.dto.response;

import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import java.util.UUID;

public record PaymentVerificationResponse(
        UUID paymentId,
        PaymentStatus status,
        CheckoutDetailResponse checkout) {
}
