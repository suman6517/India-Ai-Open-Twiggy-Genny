package com.twiggy.genie.config;

import java.math.BigDecimal;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Simple configurable pricing policy.
 *
 * <p>Defaults: flat ₹40 delivery per restaurant order and 5% tax on the food
 * subtotal. Tax is not applied to the delivery fee. All money is rounded to two
 * decimals with HALF_UP.
 */
@ConfigurationProperties(prefix = "twiggy.pricing")
public record PricingProperties(
        BigDecimal deliveryFeePerRestaurant,
        BigDecimal taxRate,
        String currency) {

    public PricingProperties {
        deliveryFeePerRestaurant = deliveryFeePerRestaurant == null
                ? new BigDecimal("40.00")
                : deliveryFeePerRestaurant;
        taxRate = taxRate == null ? new BigDecimal("0.05") : taxRate;
        currency = currency == null || currency.isBlank()
                ? "INR"
                : currency.trim().toUpperCase(Locale.ROOT);
        if (deliveryFeePerRestaurant.signum() < 0) {
            throw new IllegalArgumentException("Delivery fee must not be negative");
        }
        if (taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Tax rate must be between 0 and 1");
        }
        if (currency.length() != 3) {
            throw new IllegalArgumentException("Currency must be a three-letter code");
        }
    }
}
