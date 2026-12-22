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

    public RestaurantMapper(ModelMapper modelMapper) {
        this.modelMapper = modelMapper;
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

    private static RestaurantSummaryResponse toSummaryValue(Restaurant restaurant) {
        return new RestaurantSummaryResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getCity(),
                restaurant.getCuisine(),
                restaurant.getRating(),
                restaurant.getPriceBand(),
                restaurant.isOpen(),
                restaurant.getOpenHours(),
                restaurant.getOpenTime(),
                restaurant.getCloseTime(),
                restaurant.isClosesNextDay());
    }

    private static RestaurantDetailResponse toDetailValue(Restaurant restaurant) {
        return new RestaurantDetailResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getCity(),
                restaurant.getCuisine(),
                restaurant.getDescription(),
                restaurant.getLat(),
                restaurant.getLng(),
                restaurant.getRating(),
                restaurant.getPriceBand(),
                restaurant.isOpen(),
                restaurant.getOpenHours(),
                restaurant.getOpenTime(),
                restaurant.getCloseTime(),
                restaurant.isClosesNextDay());
    }
}
