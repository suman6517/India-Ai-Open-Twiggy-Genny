package com.twiggy.genie.refund.dto.response;

import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;

public record CheckoutCancellationResponse(
        CheckoutDetailResponse checkout,
        RefundResponse refund) {
}
