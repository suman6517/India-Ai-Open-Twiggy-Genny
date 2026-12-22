package com.twiggy.genie.dataset.dto;

import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.math.BigDecimal;
import java.util.Set;

/**
 * One validated row from {@code dishes.csv}.
 */
public record DishImportRow(
        String id,
        String restaurantId,
        String name,
        VegType vegType,
        boolean jainFriendly,
        short spiceLevel,
        Set<Allergen> allergens,
        BigDecimal price,
        short prepMinutes,
        BigDecimal rating) {
}
