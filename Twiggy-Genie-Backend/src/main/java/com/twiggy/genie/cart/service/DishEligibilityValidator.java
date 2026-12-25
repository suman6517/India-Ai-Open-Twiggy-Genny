package com.twiggy.genie.cart.service;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.DietType;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.exception.CartBusinessException;
import com.twiggy.genie.restaurant.service.RestaurantOpenStatusCalculator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Shared per-dish eligibility rules for adding to a cart and placing checkout
 * orders.
 */
@Component
public class DishEligibilityValidator {

    private final RestaurantOpenStatusCalculator openStatusCalculator;

    public DishEligibilityValidator(RestaurantOpenStatusCalculator openStatusCalculator) {
        this.openStatusCalculator = openStatusCalculator;
    }

    public void validate(AppUser user, UserProfile profile, Dish dish) {
        Restaurant restaurant = dish.getRestaurant();
        if (!openStatusCalculator.isOpenNow(
                restaurant.isOpen(),
                restaurant.getOpenTime(), restaurant.getCloseTime(), restaurant.isClosesNextDay())) {
            throw new CartBusinessException("Restaurant is currently closed");
        }
        if (!dish.isAvailable()) {
            throw new CartBusinessException("Dish is not available");
        }
        validateDietaryPreference(profile.getDietType(), dish);
        validateAllergens(user, dish);
    }

    private void validateDietaryPreference(DietType dietType, Dish dish) {
        if (dietType == null) {
            return;
        }
        boolean allowed = switch (dietType) {
            case VEG -> dish.getVegType() == VegType.VEG;
            case NONVEG -> true;
            case EGG -> dish.getVegType() == VegType.VEG || dish.getVegType() == VegType.EGG;
            case JAIN -> dish.getVegType() == VegType.VEG && dish.isJainFriendly();
        };
        if (!allowed) {
            throw new CartBusinessException(
                    "Dish does not match your saved dietary preference " + dietType);
        }
    }

    private void validateAllergens(AppUser user, Dish dish) {
        Set<Allergen> customerAllergens = user.getAllergens();
        if (customerAllergens.isEmpty()) {
            return;
        }
        Set<Allergen> dishAllergens = dish.getAllergens();
        if (dishAllergens.isEmpty()) {
            // Empty means undeclared/unknown, never confirmed allergen-free.
            throw new CartBusinessException(
                    "Dish allergen information is unavailable and cannot be considered safe");
        }
        // Non-empty declarations may still be partial; this checks only
        // declared conflicts and is not a completeness guarantee.
        List<String> conflicts = new ArrayList<>();
        for (Allergen allergen : customerAllergens) {
            if (dishAllergens.contains(allergen)) {
                conflicts.add(allergen.getDbValue());
            }
        }
        if (!conflicts.isEmpty()) {
            conflicts.sort(String::compareTo);
            throw new CartBusinessException(
                    "Dish contains your saved allergen(s): " + String.join(", ", conflicts));
        }
    }
}
