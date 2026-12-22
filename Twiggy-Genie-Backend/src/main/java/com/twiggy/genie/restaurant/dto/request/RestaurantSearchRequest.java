package com.twiggy.genie.restaurant.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Validated query parameters for restaurant discovery. Defaults are applied
 * before bean validation so absent paging/sort parameters remain valid.
 */
public record RestaurantSearchRequest(
        @Size(max = 120, message = "Name must not exceed 120 characters")
        String name,

        @Size(max = 50, message = "City must not exceed 50 characters")
        String city,

        @Size(max = 50, message = "Cuisine must not exceed 50 characters")
        String cuisine,

        @DecimalMin(value = "0.0", message = "Minimum rating must be at least 0")
        @DecimalMax(value = "5.0", message = "Minimum rating must be at most 5")
        BigDecimal minRating,

        @Min(value = 1, message = "Price band must be between 1 and 4")
        @Max(value = 4, message = "Price band must be between 1 and 4")
        Integer priceBand,

        Boolean isOpen,

        @Min(value = 0, message = "Page must be zero or greater")
        @Max(value = 1_000_000, message = "Page must not exceed 1000000")
        Integer page,

        @Min(value = 1, message = "Size must be between 1 and 50")
        @Max(value = 50, message = "Size must be between 1 and 50")
        Integer size,

        @Size(max = 100, message = "Sort must not exceed 100 characters")
        String sort) {

    public RestaurantSearchRequest {
        name = normalize(name);
        city = normalize(city);
        cuisine = normalize(cuisine);
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        sort = sort == null || sort.isBlank() ? null : sort.trim();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
