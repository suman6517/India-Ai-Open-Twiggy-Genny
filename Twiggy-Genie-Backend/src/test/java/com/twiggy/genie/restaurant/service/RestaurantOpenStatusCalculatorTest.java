package com.twiggy.genie.restaurant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RestaurantOpenStatusCalculatorTest {

    @Test
    void normalWindow_isOpenDuringHours() {
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(9, 0))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(15, 30))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(21, 59))).isTrue();
    }

    @Test
    void normalWindow_isClosedOutsideHours() {
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(8, 59))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(22, 0))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(23, 0))).isFalse();
    }

    @Test
    void overnightWindow_supportsAfterMidnight() {
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(18, 0))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(23, 30))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(0, 30))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(1, 59))).isTrue();
    }

    @Test
    void overnightWindow_isClosedOutsideWindow() {
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(2, 0))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(12, 0))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(17, 59))).isFalse();
    }

    @Test
    void isOpenNow_usesClock() {
        Clock clock = Clock.fixed(Instant.parse("2026-02-01T19:30:00Z"), ZoneOffset.UTC);
        RestaurantOpenStatusCalculator calc = new RestaurantOpenStatusCalculator(clock);
        assertThat(calc.isOpenNow(true, LocalTime.of(18, 0), LocalTime.of(2, 0), true)).isTrue();
        assertThat(calc.isOpenNow(true, LocalTime.of(9, 0), LocalTime.of(17, 0), false)).isFalse();
    }

    @Test
    void manualClosedFlagOverridesHours() {
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(false,
                LocalTime.of(9, 0), LocalTime.of(22, 0), false, LocalTime.of(12, 0))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(false,
                LocalTime.of(18, 0), LocalTime.of(2, 0), true, LocalTime.of(23, 0))).isFalse();
    }

    @Test
    void overnightWindow_aroundMidnightBoundary() {
        // 22:00-02:00 overnight window
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(22, 0), LocalTime.of(2, 0), true, LocalTime.of(23, 59, 59))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(22, 0), LocalTime.of(2, 0), true, LocalTime.of(0, 0))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(22, 0), LocalTime.of(2, 0), true, LocalTime.of(0, 1))).isTrue();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(22, 0), LocalTime.of(2, 0), true, LocalTime.of(2, 0))).isFalse();
        assertThat(RestaurantOpenStatusCalculator.isOpenAt(true,
                LocalTime.of(22, 0), LocalTime.of(2, 0), true, LocalTime.of(21, 59))).isFalse();
    }

    @Test
    void isOpenNow_usesAsiaKolkataLocalTime() {
        // 2026-02-01T18:30:00Z is 2026-02-02 00:00:00 in Asia/Kolkata (next local day).
        Clock clock = Clock.fixed(Instant.parse("2026-02-01T18:30:00Z"), ZoneOffset.ofHoursMinutes(5, 30));
        RestaurantOpenStatusCalculator calc = new RestaurantOpenStatusCalculator(clock);

        // At 00:00 Kolkata, overnight restaurant (22:00-02:00) should be OPEN.
        assertThat(calc.isOpenNow(true, LocalTime.of(22, 0), LocalTime.of(2, 0), true)).isTrue();
        // At 00:00 Kolkata, normal morning restaurant (09:00-22:00) should be CLOSED.
        assertThat(calc.isOpenNow(true, LocalTime.of(9, 0), LocalTime.of(22, 0), false)).isFalse();
    }
}

