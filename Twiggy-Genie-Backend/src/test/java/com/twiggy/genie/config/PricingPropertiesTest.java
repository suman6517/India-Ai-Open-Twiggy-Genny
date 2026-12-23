package com.twiggy.genie.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PricingPropertiesTest {

    @Test
    void appliesDocumentedDefaults() {
        PricingProperties properties = new PricingProperties(null, null, null);

        assertThat(properties.deliveryFeePerRestaurant()).isEqualByComparingTo("40.00");
        assertThat(properties.taxRate()).isEqualByComparingTo("0.05");
        assertThat(properties.currency()).isEqualTo("INR");
    }

    @Test
    void acceptsOverrides() {
        PricingProperties properties = new PricingProperties(
                new BigDecimal("25.00"), new BigDecimal("0.18"), "inr");

        assertThat(properties.deliveryFeePerRestaurant()).isEqualByComparingTo("25.00");
        assertThat(properties.taxRate()).isEqualByComparingTo("0.18");
        assertThat(properties.currency()).isEqualTo("INR");
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> new PricingProperties(
                new BigDecimal("-1.00"), new BigDecimal("0.05"), "INR"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PricingProperties(
                new BigDecimal("40.00"), new BigDecimal("1.01"), "INR"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PricingProperties(
                new BigDecimal("40.00"), new BigDecimal("0.05"), "IN"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
