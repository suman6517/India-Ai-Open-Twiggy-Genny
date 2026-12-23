package com.twiggy.genie.order.dto.response;

import com.twiggy.genie.enums.OrderStatus;
import java.math.BigDecimal;
import java.util.UUID;

public record OrderHistoryEntryResponse(
        UUID orderId,
        String restaurantId,
        String restaurantName,
        OrderStatus status,
        BigDecimal grandTotal,
        long itemCount) {
}
