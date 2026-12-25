package com.twiggy.genie.restaurant.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.twiggy.genie.config.ModelMapperConfig;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.restaurant.dto.response.RestaurantDetailResponse;
import com.twiggy.genie.restaurant.dto.response.RestaurantSummaryResponse;
import com.twiggy.genie.restaurant.service.RestaurantOpenStatusCalculator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;

class RestaurantMapperTest {

    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");
    // 19:00 UTC - inside the 18:00-02:00 overnight window used by fixtures.
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-02-01T19:00:00Z"), ZoneOffset.UTC);

    private RestaurantMapper restaurantMapper;

    @BeforeEach
    void setUp() {
        ModelMapper modelMapper = new ModelMapperConfig().modelMapper();
        restaurantMapper = new RestaurantMapper(modelMapper, new RestaurantOpenStatusCalculator(FIXED_CLOCK));
    }

    @Test
    void mapsSummaryFields() {
        Restaurant restaurant = restaurant();

        RestaurantSummaryResponse summary = restaurantMapper.toSummary(restaurant);

        assertThat(summary.id()).isEqualTo("R004");
        assertThat(summary.name()).isEqualTo("Delta Curry");
        assertThat(summary.city()).isEqualTo("Bengaluru");
        assertThat(summary.cuisine()).isEqualTo("North Indian");
        assertThat(summary.rating()).isEqualByComparingTo("4.0");
        assertThat(summary.priceBand()).isEqualTo((short) 2);
        assertThat(summary.isOpen()).isTrue();
        assertThat(summary.openHours()).isEqualTo("18:00-02:00");
        assertThat(summary.openTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(summary.closeTime()).isEqualTo(LocalTime.of(2, 0));
        assertThat(summary.closesNextDay()).isTrue();
    }

    @Test
    void mapsDetailFieldsIncludingCoordinatesAndDescription() {
        Restaurant restaurant = restaurant();

        RestaurantDetailResponse detail = restaurantMapper.toDetail(restaurant);

        assertThat(detail.id()).isEqualTo("R004");
        assertThat(detail.name()).isEqualTo("Delta Curry");
        assertThat(detail.city()).isEqualTo("Bengaluru");
        assertThat(detail.cuisine()).isEqualTo("North Indian");
        assertThat(detail.description()).isEqualTo("Late-night curry house.");
        assertThat(detail.lat()).isEqualByComparingTo("12.971599");
        assertThat(detail.lng()).isEqualByComparingTo("77.594566");
        assertThat(detail.rating()).isEqualByComparingTo("4.0");
        assertThat(detail.priceBand()).isEqualTo((short) 2);
        assertThat(detail.isOpen()).isTrue();
        assertThat(detail.openHours()).isEqualTo("18:00-02:00");
        assertThat(detail.openTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(detail.closeTime()).isEqualTo(LocalTime.of(2, 0));
        assertThat(detail.closesNextDay()).isTrue();
    }

    @Test
    void canBeCreatedTwiceAgainstTheSharedModelMapper() {
        ModelMapper shared = new ModelMapperConfig().modelMapper();
        RestaurantOpenStatusCalculator calc = new RestaurantOpenStatusCalculator(FIXED_CLOCK);
        new RestaurantMapper(shared, calc);

        assertThatCode(() -> new RestaurantMapper(shared, calc))
                .doesNotThrowAnyException();
    }

    @Test
    void mappingDoesNotMutateSharedConfigurationAfterStartup() {
        ModelMapper shared = new ModelMapperConfig().modelMapper();
        RestaurantMapper mapper = new RestaurantMapper(shared, new RestaurantOpenStatusCalculator(FIXED_CLOCK));
        int typeMapsAfterStartup = shared.getTypeMaps().size();

        mapper.toSummary(restaurant());
        mapper.toDetail(restaurant());

        assertThat(shared.getTypeMaps()).hasSize(typeMapsAfterStartup);
    }

    private Restaurant restaurant() {
        return new Restaurant(
                "R004",
                "Delta Curry",
                "Bengaluru",
                "North Indian",
                "Late-night curry house.",
                new BigDecimal("12.971599"),
                new BigDecimal("77.594566"),
                new BigDecimal("4.0"),
                "18:00-02:00",
                LocalTime.of(18, 0),
                LocalTime.of(2, 0),
                true,
                true,
                (short) 2,
                null,
                NOW,
                NOW);
    }
}
