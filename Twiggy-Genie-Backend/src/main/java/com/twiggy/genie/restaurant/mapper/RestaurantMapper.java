package com.twiggy.genie.restaurant.mapper;

import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.restaurant.dto.response.RestaurantDetailResponse;
import com.twiggy.genie.restaurant.dto.response.RestaurantSummaryResponse;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeMap;
import org.springframework.stereotype.Component;

/**
 * Maps restaurant entities to immutable API records through the shared
 * {@link ModelMapper}.
 *
 * <p>ModelMapper cannot instantiate Java records, so each record destination is
 * configured with an explicit type-map converter. This is intentional: the
 * mapping stays explicit and cannot accidentally copy sensitive entity fields.
 */
@Component
public class RestaurantMapper {

    private final ModelMapper modelMapper;
    private final com.twiggy.genie.restaurant.service.RestaurantOpenStatusCalculator openStatusCalculator;

    public RestaurantMapper(ModelMapper modelMapper,
                            com.twiggy.genie.restaurant.service.RestaurantOpenStatusCalculator openStatusCalculator) {
        this.modelMapper = modelMapper;
        this.openStatusCalculator = openStatusCalculator;
        TypeMap<Restaurant, RestaurantSummaryResponse> summaryTypeMap =
                modelMapper.getTypeMap(Restaurant.class, RestaurantSummaryResponse.class);
        if (summaryTypeMap == null) {
            summaryTypeMap = modelMapper.createTypeMap(
                    Restaurant.class, RestaurantSummaryResponse.class);
        }
        summaryTypeMap.setConverter(context -> toSummaryValue(context.getSource()));

        TypeMap<Restaurant, RestaurantDetailResponse> detailTypeMap =
                modelMapper.getTypeMap(Restaurant.class, RestaurantDetailResponse.class);
        if (detailTypeMap == null) {
            detailTypeMap = modelMapper.createTypeMap(
                    Restaurant.class, RestaurantDetailResponse.class);
        }
        detailTypeMap.setConverter(context -> toDetailValue(context.getSource()));
    }

    public RestaurantSummaryResponse toSummary(Restaurant restaurant) {
        return modelMapper.map(restaurant, RestaurantSummaryResponse.class);
    }

    public RestaurantDetailResponse toDetail(Restaurant restaurant) {
        return modelMapper.map(restaurant, RestaurantDetailResponse.class);
    }

    private RestaurantSummaryResponse toSummaryValue(Restaurant restaurant) {
        boolean openNow = openStatusCalculator.isOpenNow(
                restaurant.isOpen(),
                restaurant.getOpenTime(), restaurant.getCloseTime(), restaurant.isClosesNextDay());
        return new RestaurantSummaryResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getCity(),
                restaurant.getCuisine(),
                restaurant.getRating(),
                restaurant.getPriceBand(),
                openNow,
                restaurant.getOpenHours(),
                restaurant.getOpenTime(),
                restaurant.getCloseTime(),
                restaurant.isClosesNextDay());
    }

    private RestaurantDetailResponse toDetailValue(Restaurant restaurant) {
        boolean openNow = openStatusCalculator.isOpenNow(
                restaurant.isOpen(),
                restaurant.getOpenTime(), restaurant.getCloseTime(), restaurant.isClosesNextDay());
        return new RestaurantDetailResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getCity(),
                restaurant.getCuisine(),
                com.twiggy.genie.util.TextSanitizer.sanitizeExternalText(restaurant.getDescription()),
                restaurant.getLat(),
                restaurant.getLng(),
                restaurant.getRating(),
                restaurant.getPriceBand(),
                openNow,
                restaurant.getOpenHours(),
                restaurant.getOpenTime(),
                restaurant.getCloseTime(),
                restaurant.isClosesNextDay());
    }
}
