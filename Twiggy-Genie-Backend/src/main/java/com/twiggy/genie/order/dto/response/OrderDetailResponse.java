package com.twiggy.genie.order.dto.response;

import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderDetailResponse(
        UUID orderId,
        UUID checkoutId,
        String restaurantId,
        String restaurantName,
        OrderStatus status,
        PaymentStatus paymentStatus,
        BigDecimal itemTotal,
        BigDecimal deliveryFee,
        BigDecimal taxes,
        BigDecimal discountTotal,
        BigDecimal grandTotal,
        String currency,
        Instant placedAt,
        Instant cancelledAt,
        String cancelReason,
        OrderAddressSnapshotResponse deliveryAddress,
        List<OrderItemResponse> items,
        List<OrderStatusHistoryResponse> statusHistory) {
}
