package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Restaurant;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, String> {

    /**
     * One query handles every optional discovery filter. Null parameters mean
     * "no filter"; text matching is case-insensitive.
     */
    @Query("""
            select r from Restaurant r
            where (:name is null
                   or locate(lower(cast(:name as string)), lower(r.name)) > 0)
              and (:city is null or lower(r.city) = lower(cast(:city as string)))
              and (:cuisine is null or lower(r.cuisine) = lower(cast(:cuisine as string)))
              and (:minRating is null or r.rating >= :minRating)
              and (:priceBand is null or r.priceBand = :priceBand)
              and (:isOpen is null or r.isOpen = :isOpen)
            """)
    Page<Restaurant> search(
            @Param("name") String name,
            @Param("city") String city,
            @Param("cuisine") String cuisine,
            @Param("minRating") BigDecimal minRating,
            @Param("priceBand") Short priceBand,
            @Param("isOpen") Boolean isOpen,
            Pageable pageable);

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
