package com.twiggy.genie.refund.controller;

import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.dto.response.PageResponse;
import com.twiggy.genie.refund.dto.request.RefundHistoryRequest;
import com.twiggy.genie.refund.dto.response.RefundResponse;
import com.twiggy.genie.refund.service.RefundService;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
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
public class RefundController {

    private final RefundService refundService;
    private final CurrentUserService currentUserService;

    @GetMapping("/refunds")
    public ResponseEntity<ApiResponse<PageResponse<RefundResponse>>> history(
            @Valid @ModelAttribute RefundHistoryRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Refunds retrieved successfully",
                refundService.history(currentUserService.requireUserId(), request)));
    }

    @GetMapping("/refunds/{refundId}")
    public ResponseEntity<ApiResponse<RefundResponse>> details(
            @PathVariable UUID refundId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Refund retrieved successfully",
                refundService.getRefund(currentUserService.requireUserId(), refundId)));
    }

    @GetMapping("/orders/{orderId}/refunds")
    public ResponseEntity<ApiResponse<List<RefundResponse>>> orderRefunds(
            @PathVariable UUID orderId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Order refunds retrieved successfully",
                refundService.getOrderRefunds(currentUserService.requireUserId(), orderId)));
    }
}
