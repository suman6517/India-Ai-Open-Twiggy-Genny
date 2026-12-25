package com.twiggy.genie.checkout.controller;

import com.twiggy.genie.checkout.dto.request.CheckoutRequest;
import com.twiggy.genie.checkout.dto.request.PlaceOrderRequest;
import com.twiggy.genie.checkout.dto.response.CheckoutPreviewResponse;
import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/checkout")
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkoutService;
    private final CurrentUserService currentUserService;

    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<CheckoutPreviewResponse>> preview(
            @Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Checkout preview calculated successfully",
                checkoutService.preview(currentUserService.requireUserId(), request.addressId())));
    }

    @PostMapping("/confirm")
    public ResponseEntity<ApiResponse<CheckoutDetailResponse>> confirm(
            @Valid @RequestBody PlaceOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order placed successfully",
                checkoutService.placeOrder(currentUserService.requireUserId(), request)));
    }
}
