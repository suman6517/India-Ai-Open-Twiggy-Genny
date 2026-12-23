package com.twiggy.genie.cart.dto.response;

import com.twiggy.genie.enums.CartStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CartResponse(
        UUID id,
        String restaurantId,
        String restaurantName,
        CartStatus status,
        List<CartItemResponse> items,
        BigDecimal subtotal,
        long totalItems) {
}
