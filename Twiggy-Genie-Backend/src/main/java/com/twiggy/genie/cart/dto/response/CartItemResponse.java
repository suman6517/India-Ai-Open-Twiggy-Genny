package com.twiggy.genie.cart.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
        UUID itemId,
        String dishId,
        String dishName,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal) {
}
