package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Restaurant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, String>, JpaSpecificationExecutor<Restaurant> {

    @Query(value = """
            select exists (
                select 1 from restaurant_operators
                where user_id = :userId and restaurant_id = :restaurantId
            )
            """, nativeQuery = true)
    boolean isOperatorForRestaurant(
            @Param("userId") UUID userId,
            @Param("restaurantId") String restaurantId);
}
