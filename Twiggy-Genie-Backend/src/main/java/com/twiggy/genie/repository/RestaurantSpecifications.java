package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.VegType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.LocalTime;
import org.springframework.data.jpa.domain.Specification;

public final class RestaurantSpecifications {

    private RestaurantSpecifications() {
    }

    public static Specification<Restaurant> search(
            String name,
            String city,
            String cuisine,
            BigDecimal minRating,
            Short priceBand,
            Boolean isOpen,
            LocalTime currentTime,
            Boolean vegOnly) {
        return (root, query, cb) -> {
            Predicate predicate = cb.conjunction();

            if (name != null) {
                predicate = cb.and(predicate,
                        cb.greaterThan(
                                cb.locate(cb.lower(root.get("name")), cb.lower(cb.literal(name))),
                                0));
            }
            if (city != null) {
                predicate = cb.and(predicate,
                        cb.equal(cb.lower(root.get("city")), cb.lower(cb.literal(city))));
            }
            if (cuisine != null) {
                predicate = cb.and(predicate,
                        cb.equal(cb.lower(root.get("cuisine")), cb.lower(cb.literal(cuisine))));
            }
            if (minRating != null) {
                predicate = cb.and(predicate, cb.greaterThanOrEqualTo(root.get("rating"), minRating));
            }
            if (priceBand != null) {
                predicate = cb.and(predicate, cb.equal(root.get("priceBand"), priceBand));
            }
            if (isOpen != null && currentTime != null) {
                Predicate openNow = openNowPredicate(root, cb, currentTime);
                if (Boolean.TRUE.equals(isOpen)) {
                    predicate = cb.and(predicate, cb.isTrue(root.get("isOpen")), openNow);
                } else {
                    predicate = cb.and(predicate,
                            cb.or(cb.isFalse(root.get("isOpen")), cb.not(openNow)));
                }
            }
            if (Boolean.TRUE.equals(vegOnly)) {
                Subquery<Integer> sub = query.subquery(Integer.class);
                Root<Dish> dish = sub.from(Dish.class);
                sub.select(cb.literal(1));
                sub.where(cb.and(
                        cb.equal(dish.get("restaurant"), root),
                        cb.equal(dish.get("vegType"), VegType.VEG),
                        cb.isTrue(dish.get("isAvailable"))));
                predicate = cb.and(predicate, cb.exists(sub));
            }
            return predicate;
        };
    }

    private static Predicate openNowPredicate(
            Root<Restaurant> root,
            jakarta.persistence.criteria.CriteriaBuilder cb,
            LocalTime currentTime) {
        Predicate alwaysOpen = cb.equal(root.get("openTime"), root.get("closeTime"));

        // same day: closesNextDay=false and currentTime >= openTime and currentTime < closeTime
        Predicate sameDayOpen = cb.and(
                cb.isFalse(root.get("closesNextDay")),
                cb.greaterThanOrEqualTo(cb.literal(currentTime), root.get("openTime")),
                cb.lessThan(cb.literal(currentTime), root.get("closeTime")));

        // closesNextDay=true and (currentTime >= openTime or currentTime < closeTime)
        Predicate overnightOpen = cb.and(
                cb.isTrue(root.get("closesNextDay")),
                cb.or(
                        cb.greaterThanOrEqualTo(cb.literal(currentTime), root.get("openTime")),
                        cb.lessThan(cb.literal(currentTime), root.get("closeTime"))));

        return cb.or(alwaysOpen, sameDayOpen, overnightOpen);
    }
}
