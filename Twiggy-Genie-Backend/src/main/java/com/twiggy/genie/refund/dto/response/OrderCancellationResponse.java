package com.twiggy.genie.refund.dto.response;

import com.twiggy.genie.order.dto.response.OrderDetailResponse;

public record OrderCancellationResponse(
        OrderDetailResponse order,
        RefundResponse refund) {
}
