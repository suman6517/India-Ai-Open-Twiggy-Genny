package com.twiggy.genie.checkout.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CheckoutPreviewResponse(
        UUID cartId,
        long cartVersion,
        UUID addressId,
        List<CheckoutRestaurantPreviewResponse> restaurantGroups,
        BigDecimal itemTotal,
        BigDecimal deliveryFee,
        BigDecimal taxes,
        BigDecimal grandTotal,
        String currency,
        boolean confirmationRequired,
        UUID confirmationId,
        Instant confirmationExpiresAt) {
}
