package com.twiggy.genie.order.dto.response;

import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

public record OrderItemResponse(
        UUID itemId,
        String dishId,
        String dishName,
        VegType vegType,
        boolean jainFriendly,
        short spiceLevel,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal lineTotal,
        Set<Allergen> allergens) {
}
