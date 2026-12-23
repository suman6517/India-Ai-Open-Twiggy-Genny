package com.twiggy.genie.cart.controller;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.dto.request.UpdateCartItemRequest;
import com.twiggy.genie.cart.dto.response.CartResponse;
import com.twiggy.genie.cart.service.CartService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public ResponseEntity<ApiResponse<CartResponse>> getCart() {
        return ResponseEntity.ok(ApiResponse.success(
                "Cart retrieved successfully",
                cartService.getCart(currentUserService.requireUserId())));
    }

    @PostMapping("/items")
    public ResponseEntity<ApiResponse<CartResponse>> addItem(
            @Valid @RequestBody AddCartItemRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Item added to cart successfully",
                cartService.addItem(currentUserService.requireUserId(), request)));
    }

    @PutMapping("/items/{itemId}")
    public ResponseEntity<ApiResponse<CartResponse>> updateItem(
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateCartItemRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Cart item updated successfully",
                cartService.updateItem(currentUserService.requireUserId(), itemId, request)));
    }

    @DeleteMapping("/items/{itemId}")
    public ResponseEntity<ApiResponse<CartResponse>> removeItem(@PathVariable UUID itemId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Cart item removed successfully",
                cartService.removeItem(currentUserService.requireUserId(), itemId)));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<CartResponse>> clearCart() {
        return ResponseEntity.ok(ApiResponse.success(
                "Cart cleared successfully",
                cartService.clearCart(currentUserService.requireUserId())));
    }
}
