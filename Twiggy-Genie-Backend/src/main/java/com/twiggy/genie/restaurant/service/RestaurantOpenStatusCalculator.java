package com.twiggy.genie.restaurant.service;

import java.time.Clock;
import java.time.LocalTime;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestaurantOpenStatusCalculator {

    private final Clock clock;

    public boolean isOpenNow(boolean isOpenFlag, LocalTime openTime, LocalTime closeTime, boolean closesNextDay) {
        return isOpenAt(isOpenFlag, openTime, closeTime, closesNextDay, LocalTime.now(clock));
    }

    public static boolean isOpenAt(boolean isOpenFlag,
                                   LocalTime openTime,
                                   LocalTime closeTime,
                                   boolean closesNextDay,
                                   LocalTime now) {
        if (!isOpenFlag) {
            return false;
        }
        Objects.requireNonNull(openTime, "openTime must not be null");
        Objects.requireNonNull(closeTime, "closeTime must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (openTime.equals(closeTime)) {
            // Same open/close time is treated as always open for a full-day window.
            return true;
        }
        if (!closesNextDay) {
            // Normal same-day window: [open, close)
            return !now.isBefore(openTime) && now.isBefore(closeTime);
        }
        // Overnight window (e.g. 18:00-02:00): open from openTime..23:59:59 or 00:00..closeTime
        return !now.isBefore(openTime) || now.isBefore(closeTime);
    }
}
