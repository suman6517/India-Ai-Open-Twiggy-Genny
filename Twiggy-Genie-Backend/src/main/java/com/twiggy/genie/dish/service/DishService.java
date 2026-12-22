package com.twiggy.genie.dish.service;

import com.twiggy.genie.dish.dto.request.DishSearchRequest;
import com.twiggy.genie.dish.dto.response.DishResponse;
import com.twiggy.genie.dish.mapper.DishMapper;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.exception.DishNotFoundException;
import com.twiggy.genie.exception.InvalidSearchParameterException;
import com.twiggy.genie.exception.RestaurantNotFoundException;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.util.SearchSortResolver;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DishService {

    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "id", "id",
            "name", "name",
            "price", "price",
            "rating", "rating",
            "prepminutes", "prepMinutes",
            "spicelevel", "spiceLevel",
            "isavailable", "isAvailable");
    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Order.desc("rating"), Sort.Order.asc("id"));
    private static final List<Allergen> ALL_ALLERGENS = Arrays.asList(Allergen.values());

    private final DishRepository dishRepository;
    private final RestaurantRepository restaurantRepository;
    private final DishMapper dishMapper;

    /**
     * Searches dishes globally or within a restaurant path. When the path
     * supplies a restaurant, a conflicting query parameter is rejected.
     */
    public PageResponse<DishResponse> search(DishSearchRequest request, String pathRestaurantId) {
        String restaurantId = resolveRestaurantId(request.restaurantId(), pathRestaurantId);
        VegType vegType = parseVegType(request.vegType());
        Set<Allergen> includeAllergens = parseAllergens(request.allergens(), "allergens");
        Set<Allergen> excludeAllergens = parseAllergens(request.excludeAllergens(), "excludeAllergens");
        if (!Collections.disjoint(includeAllergens, excludeAllergens)) {
            throw new InvalidSearchParameterException(
                    "An allergen cannot be both included and excluded");
        }
        if (request.minPrice() != null && request.maxPrice() != null
                && request.minPrice().compareTo(request.maxPrice()) > 0) {
            throw new InvalidSearchParameterException(
                    "minPrice must be less than or equal to maxPrice");
        }

        Sort sort = SearchSortResolver.resolve(request.sort(), SORTABLE_FIELDS, DEFAULT_SORT);
        Page<Dish> page = dishRepository.search(
                restaurantId,
                request.name(),
                vegType,
                request.jainFriendly(),
                request.minPrice(),
                request.maxPrice(),
                request.spiceLevel() == null ? null : request.spiceLevel().shortValue(),
                request.isAvailable(),
                // Non-empty sentinels keep the generated IN clause valid when a
                // filter is absent; the matching *Empty flag short-circuits it.
                includeAllergens.isEmpty() ? ALL_ALLERGENS : includeAllergens,
                includeAllergens.isEmpty(),
                excludeAllergens.isEmpty() ? ALL_ALLERGENS : excludeAllergens,
                excludeAllergens.isEmpty(),
                PageRequest.of(request.page(), request.size(), sort));

        if (!page.isEmpty()) {
            // Initializes allergens for the selected page in one query instead
            // of one query per dish. The page entities are managed in this
            // transaction, so the mapping below sees the initialized sets.
            dishRepository.findAllByIdIn(page.getContent().stream().map(Dish::getId).toList());
        }
        return PageResponse.from(page.map(dishMapper::toResponse));
    }

    public DishResponse findById(String dishId) {
        return dishRepository.findDetailById(dishId)
                .map(dishMapper::toResponse)
                .orElseThrow(DishNotFoundException::new);
    }

    private String resolveRestaurantId(String queryRestaurantId, String pathRestaurantId) {
        String restaurantId;
        if (pathRestaurantId == null || pathRestaurantId.isBlank()) {
            restaurantId = queryRestaurantId;
        } else {
            if (queryRestaurantId != null && !queryRestaurantId.equals(pathRestaurantId)) {
                throw new InvalidSearchParameterException(
                        "restaurantId must match the restaurant in the path");
            }
            restaurantId = pathRestaurantId;
        }
        if (restaurantId != null && !restaurantRepository.existsById(restaurantId)) {
            throw new RestaurantNotFoundException();
        }
        return restaurantId;
    }

    private VegType parseVegType(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (normalized) {
            case "VEG" -> VegType.VEG;
            case "NON_VEG", "NONVEG" -> VegType.NONVEG;
            case "EGG" -> VegType.EGG;
            default -> throw new InvalidSearchParameterException(
                    "Unsupported vegType '" + value + "'. Allowed values: VEG, NON_VEG, EGG");
        };
    }

    private Set<Allergen> parseAllergens(List<String> values, String parameter) {
        Set<Allergen> allergens = new LinkedHashSet<>();
        for (String value : values) {
            try {
                allergens.add(Allergen.fromDbValue(value.trim().toLowerCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw new InvalidSearchParameterException(
                        "Unsupported " + parameter + " value '" + value + "'. Allowed values: "
                                + String.join(", ", Arrays.stream(Allergen.values())
                                        .map(Allergen::getDbValue)
                                        .sorted()
                                        .toList()));
            }
        }
        return allergens;
    }
}
