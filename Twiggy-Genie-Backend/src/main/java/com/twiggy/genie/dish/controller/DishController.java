package com.twiggy.genie.dish.controller;

import com.twiggy.genie.dish.dto.request.DishSearchRequest;
import com.twiggy.genie.dish.dto.response.DishResponse;
import com.twiggy.genie.dish.service.DishService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.dto.response.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DishController {

    private final DishService dishService;

    @GetMapping("/restaurants/{restaurantId}/dishes")
    public ResponseEntity<ApiResponse<PageResponse<DishResponse>>> listByRestaurant(
            @PathVariable String restaurantId,
            @Valid @ModelAttribute DishSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Dishes retrieved successfully", dishService.search(request, restaurantId)));
    }

    @GetMapping("/dishes")
    public ResponseEntity<ApiResponse<PageResponse<DishResponse>>> search(
            @Valid @ModelAttribute DishSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Dishes retrieved successfully", dishService.search(request, null)));
    }

    @GetMapping("/dishes/{dishId}")
    public ResponseEntity<ApiResponse<DishResponse>> details(@PathVariable String dishId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Dish retrieved successfully", dishService.findById(dishId)));
    }
}
