package com.twiggy.genie.order.controller;

import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.order.dto.request.CancelOrderRequest;
import com.twiggy.genie.order.dto.request.OrderHistoryRequest;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.dto.response.OrderHistoryResponse;
import com.twiggy.genie.order.dto.response.OrderTrackingResponse;
import com.twiggy.genie.order.service.OrderService;
import com.twiggy.genie.refund.dto.response.CheckoutCancellationResponse;
import com.twiggy.genie.refund.dto.response.OrderCancellationResponse;
import com.twiggy.genie.refund.service.RefundService;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final CheckoutService checkoutService;
    private final RefundService refundService;
    private final CurrentUserService currentUserService;

    @GetMapping("/orders")
    public ResponseEntity<ApiResponse<PageResponse<OrderHistoryResponse>>> history(
            @Valid @ModelAttribute OrderHistoryRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Orders retrieved successfully",
                orderService.history(currentUserService.requireUserId(), request)));
    }

    @GetMapping("/orders/{orderId}")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> detail(
            @PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order retrieved successfully",
                orderService.detail(currentUserService.requireUserId(), orderId)));
    }

    @GetMapping("/orders/{orderId}/tracking")
    public ResponseEntity<ApiResponse<OrderTrackingResponse>> tracking(
            @PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order tracking retrieved successfully",
                orderService.tracking(currentUserService.requireUserId(), orderId)));
    }

    @GetMapping("/checkouts/{checkoutId}")
    public ResponseEntity<ApiResponse<CheckoutDetailResponse>> checkout(
            @PathVariable UUID checkoutId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Checkout retrieved successfully",
                checkoutService.getCheckout(currentUserService.requireUserId(), checkoutId)));
    }

    @PostMapping("/orders/{orderId}/cancel")
    public ResponseEntity<ApiResponse<OrderCancellationResponse>> cancel(
            @PathVariable UUID orderId,
            @Valid @RequestBody CancelOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order cancelled successfully",
                refundService.cancelOrder(
                        currentUserService.requireUserId(), orderId, request)));
    }

    @PostMapping("/checkouts/{checkoutId}/cancel")
    public ResponseEntity<ApiResponse<CheckoutCancellationResponse>> cancelCheckout(
            @PathVariable UUID checkoutId,
            @Valid @RequestBody CancelOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Checkout cancelled successfully",
                refundService.cancelCheckout(
                        currentUserService.requireUserId(), checkoutId, request)));
    }
}
