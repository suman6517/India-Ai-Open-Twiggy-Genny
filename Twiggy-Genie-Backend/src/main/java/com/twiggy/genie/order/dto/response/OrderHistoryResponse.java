package com.twiggy.genie.order.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderHistoryResponse(
        UUID checkoutId,
        Instant createdAt,
        BigDecimal grandTotal,
        String currency,
        List<OrderHistoryEntryResponse> orders) {
}
