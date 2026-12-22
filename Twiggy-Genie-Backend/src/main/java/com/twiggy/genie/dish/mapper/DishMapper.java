package com.twiggy.genie.dish.mapper;

import com.twiggy.genie.dish.dto.response.DishResponse;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.enums.Allergen;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeMap;
import org.springframework.stereotype.Component;

/**
 * Maps dish entities to immutable API records through the shared
 * {@link ModelMapper}. The record converter is explicit so only allow-listed
 * fields are exposed.
 */
@Component
public class DishMapper {

    private final ModelMapper modelMapper;

    public DishMapper(ModelMapper modelMapper) {
        this.modelMapper = modelMapper;
        TypeMap<Dish, DishResponse> typeMap =
                modelMapper.getTypeMap(Dish.class, DishResponse.class);
        if (typeMap == null) {
            typeMap = modelMapper.createTypeMap(Dish.class, DishResponse.class);
        }
        typeMap.setConverter(context -> toResponseValue(context.getSource()));
    }

    public DishResponse toResponse(Dish dish) {
        return modelMapper.map(dish, DishResponse.class);
    }

    private static DishResponse toResponseValue(Dish dish) {
        Set<Allergen> allergens = dish.getAllergens().stream()
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new DishResponse(
                dish.getId(),
                dish.getName(),
                dish.getRestaurant().getId(),
                dish.getRestaurant().getName(),
                dish.getVegType(),
                dish.isJainFriendly(),
                dish.getSpiceLevel(),
                dish.getPrice(),
                dish.getPrepMinutes(),
                dish.getRating(),
                dish.isAvailable(),
                allergens,
                !allergens.isEmpty());
    }
}
