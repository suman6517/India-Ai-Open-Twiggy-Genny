package com.twiggy.genie.dish.dto.response;

import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.math.BigDecimal;
import java.util.Set;

/**
 * Dish API representation, including the restaurant reference and dietary
 * information.
 *
 * <p>{@code allergensDeclared} is false when no allergen rows exist. The schema
 * cannot distinguish that from a genuinely allergen-free dish, so false means
 * "unknown/undeclared", never "safe". A true value is not a completeness
 * guarantee either; declarations may be partial.
 */
public record DishResponse(
        String id,
        String name,
        String restaurantId,
        String restaurantName,
        VegType vegType,
        boolean jainFriendly,
        short spiceLevel,
        BigDecimal price,
        short prepMinutes,
        BigDecimal rating,
        boolean isAvailable,
        Set<Allergen> allergens,
        boolean allergensDeclared) {
}
