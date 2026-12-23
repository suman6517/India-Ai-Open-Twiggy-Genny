package com.twiggy.genie.order.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CheckoutDetailResponse(
        UUID checkoutId,
        UUID cartId,
        List<OrderDetailResponse> orders,
        BigDecimal itemTotal,
        BigDecimal deliveryFee,
        BigDecimal taxes,
        BigDecimal grandTotal,
        String currency,
        Instant createdAt) {
}
