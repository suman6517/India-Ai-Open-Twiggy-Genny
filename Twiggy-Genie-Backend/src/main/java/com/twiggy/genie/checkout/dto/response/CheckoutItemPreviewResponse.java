package com.twiggy.genie.checkout.dto.response;

import java.math.BigDecimal;

public record CheckoutItemPreviewResponse(
        String dishId,
        String dishName,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal) {
}
