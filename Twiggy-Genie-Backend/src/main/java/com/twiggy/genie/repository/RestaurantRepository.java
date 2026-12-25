package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Restaurant;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
              and (:isOpen is null
                   or (:isOpen = true and r.isOpen = true and (
                        (r.openTime = r.closeTime)
                        or (r.closesNextDay = false and :currentTime >= r.openTime and :currentTime < r.closeTime)
                        or (r.closesNextDay = true and (:currentTime >= r.openTime or :currentTime < r.closeTime))
                   ))
                   or (:isOpen = false and (r.isOpen = false or not (
                        (r.openTime = r.closeTime)
                        or (r.closesNextDay = false and :currentTime >= r.openTime and :currentTime < r.closeTime)
                        or (r.closesNextDay = true and (:currentTime >= r.openTime or :currentTime < r.closeTime))
                   ))))
              and (:vegOnly is null or :vegOnly = false
                   or exists (
                        select 1 from Dish d
                        where d.restaurant = r
                          and d.vegType = com.twiggy.genie.enums.VegType.VEG
                          and d.isAvailable = true
                   ))
            """)
    Page<Restaurant> search(
            @Param("name") String name,
            @Param("city") String city,
            @Param("cuisine") String cuisine,
            @Param("minRating") BigDecimal minRating,
            @Param("priceBand") Short priceBand,
            @Param("isOpen") Boolean isOpen,
            @Param("currentTime") java.time.LocalTime currentTime,
            @Param("vegOnly") Boolean vegOnly,
            Pageable pageable);

    @Query("""
            select r from Restaurant r
            where (:name is null
                   or locate(lower(cast(:name as string)), lower(r.name)) > 0)
              and (:city is null or lower(r.city) = lower(cast(:city as string)))
              and (:cuisine is null or lower(r.cuisine) = lower(cast(:cuisine as string)))
              and (:minRating is null or r.rating >= :minRating)
              and (:priceBand is null or r.priceBand = :priceBand)
              and (:isOpen is null
                   or (:isOpen = true and r.isOpen = true and (
                        (r.openTime = r.closeTime)
                        or (r.closesNextDay = false and :currentTime >= r.openTime and :currentTime < r.closeTime)
                        or (r.closesNextDay = true and (:currentTime >= r.openTime or :currentTime < r.closeTime))
                   ))
                   or (:isOpen = false and (r.isOpen = false or not (
                        (r.openTime = r.closeTime)
                        or (r.closesNextDay = false and :currentTime >= r.openTime and :currentTime < r.closeTime)
                        or (r.closesNextDay = true and (:currentTime >= r.openTime or :currentTime < r.closeTime))
                   ))))
              and (:vegOnly is null or :vegOnly = false
                   or exists (
                        select 1 from Dish d
                        where d.restaurant = r
                          and d.vegType = com.twiggy.genie.enums.VegType.VEG
                          and d.isAvailable = true
                   ))
            """)
    java.util.List<Restaurant> searchAll(
            @Param("name") String name,
            @Param("city") String city,
            @Param("cuisine") String cuisine,
            @Param("minRating") BigDecimal minRating,
            @Param("priceBand") Short priceBand,
            @Param("isOpen") Boolean isOpen,
            @Param("currentTime") java.time.LocalTime currentTime,
            @Param("vegOnly") Boolean vegOnly,
            Sort sort);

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
