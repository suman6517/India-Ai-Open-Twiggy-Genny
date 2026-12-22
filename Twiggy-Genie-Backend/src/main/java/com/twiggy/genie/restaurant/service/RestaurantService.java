package com.twiggy.genie.restaurant.service;

import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.exception.InvalidSearchParameterException;
import com.twiggy.genie.exception.RestaurantNotFoundException;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.restaurant.dto.request.RestaurantSearchRequest;
import com.twiggy.genie.restaurant.dto.response.RestaurantDetailResponse;
import com.twiggy.genie.restaurant.dto.response.RestaurantSummaryResponse;
import com.twiggy.genie.restaurant.mapper.RestaurantMapper;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantService {

    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "id", "id",
            "name", "name",
            "city", "city",
            "cuisine", "cuisine",
            "rating", "rating",
            "priceband", "priceBand",
            "isopen", "isOpen");
    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Order.desc("rating"), Sort.Order.asc("id"));

    private final RestaurantRepository restaurantRepository;
    private final RestaurantMapper restaurantMapper;

    public PageResponse<RestaurantSummaryResponse> search(RestaurantSearchRequest request) {
        Sort sort = resolveSort(request.sort());
        Page<Restaurant> page = restaurantRepository.search(
                request.name(),
                request.city(),
                request.cuisine(),
                request.minRating(),
                request.priceBand() == null ? null : request.priceBand().shortValue(),
                request.isOpen(),
                PageRequest.of(request.page(), request.size(), sort));
        return PageResponse.from(page.map(restaurantMapper::toSummary));
    }

    public RestaurantDetailResponse findById(String id) {
        return restaurantRepository.findById(id)
                .map(restaurantMapper::toDetail)
                .orElseThrow(RestaurantNotFoundException::new);
    }

    private Sort resolveSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return DEFAULT_SORT;
        }
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || parts[0].isBlank()) {
            throw new InvalidSearchParameterException(
                    "Sort must use the format 'field' or 'field,asc|desc'");
        }
        String property = SORTABLE_FIELDS.get(parts[0].trim().toLowerCase(Locale.ROOT));
        if (property == null) {
            throw new InvalidSearchParameterException(
                    "Unsupported sort field. Allowed fields: "
                            + String.join(", ", SORTABLE_FIELDS.keySet().stream().sorted().toList()));
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            direction = switch (parts[1].trim().toLowerCase(Locale.ROOT)) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw new InvalidSearchParameterException(
                        "Sort direction must be 'asc' or 'desc'");
            };
        }
        Sort resolved = Sort.by(direction, property);
        // Always provide a deterministic tie-breaker.
        return "id".equals(property) ? resolved : resolved.and(Sort.by("id").ascending());
    }
}
