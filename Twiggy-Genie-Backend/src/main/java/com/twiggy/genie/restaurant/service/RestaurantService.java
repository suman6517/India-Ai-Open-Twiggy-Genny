package com.twiggy.genie.restaurant.service;

import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.exception.InvalidSearchParameterException;
import com.twiggy.genie.exception.RestaurantNotFoundException;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.restaurant.dto.request.RestaurantSearchRequest;
import com.twiggy.genie.restaurant.dto.response.RestaurantDetailResponse;
import com.twiggy.genie.restaurant.dto.response.RestaurantSummaryResponse;
import com.twiggy.genie.restaurant.mapper.RestaurantMapper;
import com.twiggy.genie.util.SearchSortResolver;
import java.math.BigDecimal;
import java.util.List;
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
    private final DishRepository dishRepository;
    private final RestaurantMapper restaurantMapper;
    private final java.time.Clock clock;

    public PageResponse<RestaurantSummaryResponse> search(RestaurantSearchRequest request) {
        validateEtaRequest(request);
        Sort sort = SearchSortResolver.resolve(request.sort(), SORTABLE_FIELDS, DEFAULT_SORT);
        java.time.LocalTime now = java.time.LocalTime.now(clock);

        if (request.maxEtaMinutes() == null) {
            Page<Restaurant> page = restaurantRepository.search(
                    request.name(),
                    request.city(),
                    request.cuisine(),
                    request.minRating(),
                    request.priceBand() == null ? null : request.priceBand().shortValue(),
                    request.isOpen(),
                    now,
                    request.veg(),
                    PageRequest.of(request.page(), request.size(), sort));
            return PageResponse.from(page.map(restaurantMapper::toSummary));
        }

        // ETA depends on distance from caller location + min available prep time.
        // Dataset is small (120 restaurants), so we filter in-memory after DB pre-filtering.
        List<Restaurant> candidates = restaurantRepository.searchAll(
                request.name(),
                request.city(),
                request.cuisine(),
                request.minRating(),
                request.priceBand() == null ? null : request.priceBand().shortValue(),
                request.isOpen(),
                now,
                request.veg(),
                sort);

        List<String> ids = candidates.stream().map(Restaurant::getId).toList();
        Map<String, Integer> minPrepByRestaurant = new java.util.HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] row : dishRepository.findMinAvailablePrepMinutesByRestaurantIds(ids)) {
                String restaurantId = (String) row[0];
                Number minPrep = (Number) row[1];
                minPrepByRestaurant.put(restaurantId, minPrep == null ? 30 : minPrep.intValue());
            }
        }

        double userLat = request.lat().doubleValue();
        double userLng = request.lng().doubleValue();
        List<Restaurant> filtered = new java.util.ArrayList<>();
        for (Restaurant restaurant : candidates) {
            int prepMinutes = minPrepByRestaurant.getOrDefault(restaurant.getId(), 30);
            double distanceKm = haversineKm(userLat, userLng,
                    restaurant.getLat().doubleValue(), restaurant.getLng().doubleValue());
            int etaMinutes = (int) Math.ceil(prepMinutes + (distanceKm / 20.0) * 60.0);
            if (etaMinutes <= request.maxEtaMinutes()) {
                filtered.add(restaurant);
            }
        }

        int pageNo = request.page();
        int size = request.size();
        int from = Math.min(pageNo * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        List<RestaurantSummaryResponse> content = filtered.subList(from, to).stream()
                .map(restaurantMapper::toSummary)
                .toList();
        int totalPages = (int) Math.ceil((double) filtered.size() / (double) size);
        return new PageResponse<>(content, pageNo, size, filtered.size(), totalPages, pageNo == 0, pageNo >= totalPages - 1);
    }

    private void validateEtaRequest(RestaurantSearchRequest request) {
        if (request.maxEtaMinutes() != null && (request.lat() == null || request.lng() == null)) {
            throw new InvalidSearchParameterException(
                    "lat and lng are required when maxEtaMinutes is provided");
        }
        if ((request.lat() == null) != (request.lng() == null)) {
            throw new InvalidSearchParameterException("lat and lng must be provided together");
        }
    }

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return earthRadiusKm * c;
    }

    public RestaurantDetailResponse findById(String id) {
        return restaurantRepository.findById(id)
                .map(restaurantMapper::toDetail)
                .orElseThrow(RestaurantNotFoundException::new);
    }
}
