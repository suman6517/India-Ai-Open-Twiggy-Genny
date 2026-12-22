package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.enums.VegType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DishRepository extends JpaRepository<Dish, String> {

    Page<Dish> findByRestaurantId(String restaurantId, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrue(String restaurantId, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrueAndVegType(
            String restaurantId, VegType vegType, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrueAndJainFriendlyTrue(
            String restaurantId, Pageable pageable);
}
