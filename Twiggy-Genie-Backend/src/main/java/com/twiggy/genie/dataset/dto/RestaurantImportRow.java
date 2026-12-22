package com.twiggy.genie.dataset.dto;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * One validated row from {@code restaurants.csv}.
 */
public record RestaurantImportRow(
        String id,
        String name,
        String city,
        String cuisine,
        String description,
        BigDecimal lat,
        BigDecimal lng,
        BigDecimal rating,
        String openHours,
        LocalTime openTime,
        LocalTime closeTime,
        boolean closesNextDay,
        boolean isOpen,
        short priceBand) {
}
