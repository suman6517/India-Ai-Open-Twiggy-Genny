package com.twiggy.genie.checkout.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CheckoutRestaurantPreviewResponse(
        String restaurantId,
        String restaurantName,
        List<CheckoutItemPreviewResponse> items,
        BigDecimal itemTotal,
        BigDecimal deliveryFee,
        BigDecimal taxes,
        BigDecimal grandTotal) {
}
