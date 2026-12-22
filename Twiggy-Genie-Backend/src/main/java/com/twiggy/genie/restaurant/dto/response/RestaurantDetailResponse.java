package com.twiggy.genie.restaurant.dto.response;

import java.math.BigDecimal;
import java.time.LocalTime;

public record RestaurantDetailResponse(
        String id,
        String name,
        String city,
        String cuisine,
        String description,
        BigDecimal lat,
        BigDecimal lng,
        BigDecimal rating,
        short priceBand,
        boolean isOpen,
        String openHours,
        LocalTime openTime,
        LocalTime closeTime,
        boolean closesNextDay) {
}
