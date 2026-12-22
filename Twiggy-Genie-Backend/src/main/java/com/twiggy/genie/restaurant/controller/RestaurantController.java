package com.twiggy.genie.restaurant.controller;

import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.restaurant.dto.request.RestaurantSearchRequest;
import com.twiggy.genie.restaurant.dto.response.RestaurantDetailResponse;
import com.twiggy.genie.restaurant.dto.response.RestaurantSummaryResponse;
import com.twiggy.genie.restaurant.service.RestaurantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/restaurants")
@RequiredArgsConstructor
public class RestaurantController {

    private final RestaurantService restaurantService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<RestaurantSummaryResponse>>> list(
            @Valid @ModelAttribute RestaurantSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Restaurants retrieved successfully", restaurantService.search(request)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RestaurantDetailResponse>> details(
            @PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success(
                "Restaurant retrieved successfully", restaurantService.findById(id)));
    }
}
