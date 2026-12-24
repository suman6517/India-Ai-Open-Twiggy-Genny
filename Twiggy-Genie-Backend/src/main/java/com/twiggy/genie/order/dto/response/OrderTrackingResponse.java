package com.twiggy.genie.order.dto.response;

import com.twiggy.genie.enums.OrderStatus;
import java.util.List;
import java.util.UUID;

public record OrderTrackingResponse(
        UUID orderId,
        UUID checkoutId,
        String restaurantId,
        String restaurantName,
        OrderStatus status,
        List<OrderStatusHistoryResponse> statusHistory) {
}
