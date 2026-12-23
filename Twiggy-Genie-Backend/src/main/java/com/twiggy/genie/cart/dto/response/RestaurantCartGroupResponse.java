package com.twiggy.genie.cart.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record RestaurantCartGroupResponse(
        String restaurantId,
        String restaurantName,
        List<CartItemResponse> items,
        BigDecimal restaurantSubtotal) {
}
