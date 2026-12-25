package com.twiggy.genie.auth.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record EvalTokenRequest(
        @NotBlank(message = "Diet is required")
        String diet,

        @NotNull(message = "Allergens are required")
        List<@NotBlank(message = "Allergen must not be blank") String> allergens,

        @NotBlank(message = "City is required")
        @Size(max = 50, message = "City must not exceed 50 characters")
        String city,

        @NotNull(message = "Budget is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "Budget must be greater than 0")
        @DecimalMax(value = "99999999.99", message = "Budget is too large")
        BigDecimal budget) {

    public EvalTokenRequest {
        diet = diet == null ? null : diet.trim();
        city = city == null ? null : city.trim();
        allergens = allergens == null ? List.of() : List.copyOf(allergens);
    }
}
