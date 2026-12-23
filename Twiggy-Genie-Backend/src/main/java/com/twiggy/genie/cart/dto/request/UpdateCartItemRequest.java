package com.twiggy.genie.cart.dto.request;

import com.twiggy.genie.cart.CartLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record UpdateCartItemRequest(
        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be positive")
        @Max(value = CartLimits.MAX_ITEM_QUANTITY,
                message = "Quantity must not exceed " + CartLimits.MAX_ITEM_QUANTITY)
        Integer quantity) {
}
