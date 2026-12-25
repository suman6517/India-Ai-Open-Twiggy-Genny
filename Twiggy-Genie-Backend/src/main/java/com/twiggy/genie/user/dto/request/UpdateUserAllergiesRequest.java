package com.twiggy.genie.user.dto.request;

import com.twiggy.genie.enums.Allergen;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Full replacement of the current customer's saved allergies.
 * An empty list clears all saved allergies.
 */
public record UpdateUserAllergiesRequest(
        @NotNull(message = "Allergens are required")
        List<Allergen> allergens) {

    public UpdateUserAllergiesRequest {
        allergens = allergens == null ? List.of() : List.copyOf(allergens);
    }
}
