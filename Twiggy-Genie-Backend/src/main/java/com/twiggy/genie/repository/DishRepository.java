package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DishRepository extends JpaRepository<Dish, String> {

    /**
     * Loads dishes with their allergens initialized in one query. Used by the
     * dataset importer and by discovery after a page has been selected.
     */
    @EntityGraph(attributePaths = "allergens")
    List<Dish> findAllByIdIn(Collection<String> ids);

    /**
     * Discovery query. Restaurant is fetched as a to-one association (safe with
     * pagination); allergens are filtered through EXISTS subqueries, so no
     * duplicate dish rows are produced.
     *
     * <p>Exclusion is conservative: a dish must have at least one declared
     * allergen to qualify, because an empty allergen set means unknown, not
     * confirmed safe. A non-empty declaration is still not a completeness
     * guarantee, so {@code allergensDeclared=true} must not be treated as a
     * safety certification.
     *
     * <p>Callers must keep {@code *AllergensEmpty} in sync with the matching
     * collection. Empty collections must pass {@code true}; non-empty
     * collections must pass {@code false}.
     */
    @EntityGraph(attributePaths = "restaurant")
    @Query("""
            select d from Dish d
            where (:restaurantId is null or d.restaurant.id = :restaurantId)
              and (:name is null
                   or locate(lower(cast(:name as string)), lower(d.name)) > 0)
              and (:vegType is null or d.vegType = :vegType)
              and (:jainFriendly is null or d.jainFriendly = :jainFriendly)
              and (:minPrice is null or d.price >= :minPrice)
              and (:maxPrice is null or d.price <= :maxPrice)
              and (:spiceLevel is null or d.spiceLevel = :spiceLevel)
              and (:isAvailable is null or d.isAvailable = :isAvailable)
              and (:includeAllergensEmpty = true
                   or exists (select a from d.allergens a where a in :includeAllergens))
              and (:excludeAllergensEmpty = true
                   or (not exists (select a from d.allergens a where a in :excludeAllergens)
                       and d.allergens is not empty))
            """)
    Page<Dish> search(
            @Param("restaurantId") String restaurantId,
            @Param("name") String name,
            @Param("vegType") VegType vegType,
            @Param("jainFriendly") Boolean jainFriendly,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("spiceLevel") Short spiceLevel,
            @Param("isAvailable") Boolean isAvailable,
            @Param("includeAllergens") Collection<Allergen> includeAllergens,
            @Param("includeAllergensEmpty") boolean includeAllergensEmpty,
            @Param("excludeAllergens") Collection<Allergen> excludeAllergens,
            @Param("excludeAllergensEmpty") boolean excludeAllergensEmpty,
            Pageable pageable);

    @EntityGraph(attributePaths = {"restaurant", "allergens"})
    @Query("select d from Dish d where d.id = :id")
    Optional<Dish> findDetailById(@Param("id") String id);

    @Query("""
            select d.restaurant.id as restaurantId, min(d.prepMinutes) as minPrepMinutes
            from Dish d
            where d.isAvailable = true and d.restaurant.id in :restaurantIds
            group by d.restaurant.id
            """)
    List<Object[]> findMinAvailablePrepMinutesByRestaurantIds(@Param("restaurantIds") Collection<String> restaurantIds);
}
