package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.enums.VegType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DishRepository extends JpaRepository<Dish, String> {

    /**
     * Loads dishes with their allergens initialized in one query. Used by the
     * dataset importer so upserts do not trigger one allergen query per dish.
     */
    @EntityGraph(attributePaths = "allergens")
    List<Dish> findAllByIdIn(Collection<String> ids);

    Page<Dish> findByRestaurantId(String restaurantId, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrue(String restaurantId, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrueAndVegType(
            String restaurantId, VegType vegType, Pageable pageable);

    Page<Dish> findByRestaurantIdAndIsAvailableTrueAndJainFriendlyTrue(
            String restaurantId, Pageable pageable);
}
