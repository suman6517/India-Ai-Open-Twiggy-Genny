package com.twiggy.genie.dish.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.twiggy.genie.config.ModelMapperConfig;
import com.twiggy.genie.dish.dto.response.DishResponse;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;

class DishMapperTest {

    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    private DishMapper dishMapper;
    private Restaurant restaurant;

    @BeforeEach
    void setUp() {
        ModelMapper modelMapper = new ModelMapperConfig().modelMapper();
        dishMapper = new DishMapper(modelMapper);
        restaurant = new Restaurant(
                "R001", "Alpha Kitchen", "Bengaluru", "North Indian", "Alpha description",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal("4.5"), "10:00-23:00", LocalTime.of(10, 0),
                LocalTime.of(23, 0), false, true, (short) 2, null, NOW, NOW);
    }

    @Test
    void mapsAllFieldsAndSortsAllergens() {
        Dish dish = dish(VegType.VEG, true, true, "250.00", (short) 2, (short) 15,
                "4.5", Allergen.GLUTEN, Allergen.DAIRY);

        DishResponse response = dishMapper.toResponse(dish);

        assertThat(response.id()).isEqualTo("D0001");
        assertThat(response.name()).isEqualTo("Paneer Tikka");
        assertThat(response.restaurantId()).isEqualTo("R001");
        assertThat(response.restaurantName()).isEqualTo("Alpha Kitchen");
        assertThat(response.vegType()).isEqualTo(VegType.VEG);
        assertThat(response.jainFriendly()).isTrue();
        assertThat(response.spiceLevel()).isEqualTo((short) 2);
        assertThat(response.price()).isEqualByComparingTo("250.00");
        assertThat(response.prepMinutes()).isEqualTo((short) 15);
        assertThat(response.rating()).isEqualByComparingTo("4.5");
        assertThat(response.isAvailable()).isTrue();
        assertThat(response.allergens()).containsExactly(Allergen.DAIRY, Allergen.GLUTEN);
        assertThat(response.allergensDeclared()).isTrue();
    }

    @Test
    void emptyAllergenSetIsReportedAsUndeclaredNotSafe() {
        Dish dish = dish(VegType.VEG, false, true, "150.00", (short) 1, (short) 10,
                "4.8");

        DishResponse response = dishMapper.toResponse(dish);

        assertThat(response.allergens()).isEmpty();
        assertThat(response.allergensDeclared()).isFalse();
    }

    private Dish dish(VegType vegType, boolean jainFriendly, boolean available,
                      String price, short spiceLevel, short prepMinutes,
                      String rating, Allergen... allergens) {
        Dish dish = new Dish(
                "D0001", restaurant, "Paneer Tikka", vegType, jainFriendly, spiceLevel,
                new BigDecimal(price), prepMinutes, new BigDecimal(rating), available,
                null, NOW, NOW);
        for (Allergen allergen : allergens) {
            dish.addAllergen(allergen);
        }
        return dish;
    }
}
