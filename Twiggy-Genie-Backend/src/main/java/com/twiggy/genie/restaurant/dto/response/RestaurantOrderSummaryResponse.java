package com.twiggy.genie.restaurant.dto.response;

import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RestaurantOrderSummaryResponse(
        UUID orderId,
        UUID checkoutId,
        String restaurantId,
        String restaurantName,
        OrderStatus status,
        PaymentStatus paymentStatus,
        BigDecimal itemTotal,
        BigDecimal deliveryFee,
        BigDecimal taxes,
        BigDecimal grandTotal,
        String currency,
        Instant placedAt) {
}
