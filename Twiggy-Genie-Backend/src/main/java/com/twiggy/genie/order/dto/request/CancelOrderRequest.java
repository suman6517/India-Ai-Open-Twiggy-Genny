package com.twiggy.genie.order.dto.request;

import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason) {

    public CancelOrderRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
