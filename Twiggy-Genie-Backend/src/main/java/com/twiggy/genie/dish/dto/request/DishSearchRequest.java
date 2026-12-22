package com.twiggy.genie.dish.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Validated query contract shared by dish search and restaurant-specific dish
 * listing.
 *
 * <p>Allergen filters are declarations-based: the schema has no completeness
 * marker, so an empty allergen set means "undeclared/unknown", never confirmed
 * absence. Exclusion only accepts dishes with at least one declaration; even
 * then, a declaration is not a safety guarantee.
 */
public record DishSearchRequest(
        @Size(max = 10, message = "Restaurant ID must not exceed 10 characters")
        String restaurantId,

        @Size(max = 150, message = "Name must not exceed 150 characters")
        String name,

        @Size(max = 10, message = "Veg type must not exceed 10 characters")
        String vegType,

        Boolean jainFriendly,

        @Size(max = 20, message = "At most 20 allergens may be included")
        List<@Size(max = 30, message = "Allergen value is too long") String> allergens,

        @Size(max = 20, message = "At most 20 allergens may be excluded")
        List<@Size(max = 30, message = "Allergen value is too long") String> excludeAllergens,

        @DecimalMin(value = "0.0", message = "Minimum price must be at least 0")
        @DecimalMax(value = "99999999.99", message = "Minimum price is too large")
        BigDecimal minPrice,

        @DecimalMin(value = "0.0", message = "Maximum price must be at least 0")
        @DecimalMax(value = "99999999.99", message = "Maximum price is too large")
        BigDecimal maxPrice,

        @Min(value = 0, message = "Spice level must be between 0 and 5")
        @Max(value = 5, message = "Spice level must be between 0 and 5")
        Integer spiceLevel,

        Boolean isAvailable,

        @Min(value = 0, message = "Page must be zero or greater")
        @Max(value = 1_000_000, message = "Page must not exceed 1000000")
        Integer page,

        @Min(value = 1, message = "Size must be between 1 and 50")
        @Max(value = 50, message = "Size must be between 1 and 50")
        Integer size,

        @Size(max = 100, message = "Sort must not exceed 100 characters")
        String sort) {

    public DishSearchRequest {
        restaurantId = normalize(restaurantId);
        name = normalize(name);
        vegType = normalize(vegType);
        allergens = normalizeList(allergens);
        excludeAllergens = normalizeList(excludeAllergens);
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        sort = sort == null || sort.isBlank() ? null : sort.trim();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static List<String> normalizeList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            for (String part : value.split(",")) {
                String token = part.trim().toLowerCase(Locale.ROOT);
                if (!token.isEmpty()) {
                    normalized.add(token);
                }
            }
        }
        return List.copyOf(new ArrayList<>(normalized));
    }
}
