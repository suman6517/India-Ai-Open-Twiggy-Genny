package com.twiggy.genie.repository;

import com.twiggy.genie.entity.Restaurant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantRepository extends JpaRepository<Restaurant, String> {

    Page<Restaurant> findByIsOpenTrue(Pageable pageable);

    Page<Restaurant> findByCity(String city, Pageable pageable);

    Page<Restaurant> findByCityAndIsOpenTrue(String city, Pageable pageable);

    Page<Restaurant> findByCityAndCuisineAndIsOpenTrue(String city, String cuisine, Pageable pageable);
}
