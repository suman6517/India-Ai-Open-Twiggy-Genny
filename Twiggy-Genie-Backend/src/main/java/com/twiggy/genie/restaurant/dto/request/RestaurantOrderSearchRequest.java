package com.twiggy.genie.restaurant.dto.request;

import com.twiggy.genie.enums.OrderStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record RestaurantOrderSearchRequest(
        OrderStatus status,

        @Min(value = 0, message = "Page must be zero or greater")
        @Max(value = 1_000_000, message = "Page must not exceed 1000000")
        Integer page,

        @Min(value = 1, message = "Size must be between 1 and 50")
        @Max(value = 50, message = "Size must be between 1 and 50")
        Integer size,

        @Size(max = 100, message = "Sort must not exceed 100 characters")
        String sort) {

    public RestaurantOrderSearchRequest {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        sort = sort == null || sort.isBlank() ? null : sort.trim();
    }
}
