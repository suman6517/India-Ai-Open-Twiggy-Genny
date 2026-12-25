package com.twiggy.genie.user.dto.response;

import com.twiggy.genie.enums.Allergen;
import java.util.List;

public record UserAllergiesResponse(List<Allergen> allergens) {
}
