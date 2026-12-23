package com.twiggy.genie.cart.dto.request;

import com.twiggy.genie.cart.CartLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AddCartItemRequest(
        @NotBlank(message = "Dish ID is required")
        @Size(max = 10, message = "Dish ID must not exceed 10 characters")
        String dishId,

        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be positive")
        @Max(value = CartLimits.MAX_ITEM_QUANTITY,
                message = "Quantity must not exceed " + CartLimits.MAX_ITEM_QUANTITY)
        Integer quantity) {
}
