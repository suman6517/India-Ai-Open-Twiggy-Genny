package com.twiggy.genie.restaurant.controller;

import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.restaurant.dto.request.RejectOrderRequest;
import com.twiggy.genie.restaurant.dto.request.RestaurantOrderSearchRequest;
import com.twiggy.genie.restaurant.dto.request.UpdateOrderStatusRequest;
import com.twiggy.genie.restaurant.dto.response.RestaurantOrderSummaryResponse;
import com.twiggy.genie.restaurant.service.RestaurantOrderService;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/restaurants/{restaurantId}/orders")
@RequiredArgsConstructor
public class RestaurantOrderController {

    private final RestaurantOrderService restaurantOrderService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<RestaurantOrderSummaryResponse>>> list(
            @PathVariable String restaurantId,
            @Valid @ModelAttribute RestaurantOrderSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Restaurant orders retrieved successfully",
                restaurantOrderService.list(
                        currentUserService.requireUserId(), restaurantId, request)));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> detail(
            @PathVariable String restaurantId,
            @PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Restaurant order retrieved successfully",
                restaurantOrderService.detail(
                        currentUserService.requireUserId(), restaurantId, orderId)));
    }

    @PostMapping("/{orderId}/accept")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> accept(
            @PathVariable String restaurantId,
            @PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order accepted successfully",
                restaurantOrderService.accept(
                        currentUserService.requireUserId(), restaurantId, orderId)));
    }

    @PostMapping("/{orderId}/reject")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> reject(
            @PathVariable String restaurantId,
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) RejectOrderRequest request) {
        RejectOrderRequest safeRequest = request == null ? new RejectOrderRequest(null) : request;
        return ResponseEntity.ok(ApiResponse.success(
                "Order rejected successfully",
                restaurantOrderService.reject(
                        currentUserService.requireUserId(), restaurantId, orderId, safeRequest)));
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> updateStatus(
            @PathVariable String restaurantId,
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order status updated successfully",
                restaurantOrderService.updateStatus(
                        currentUserService.requireUserId(), restaurantId, orderId, request)));
    }
}
