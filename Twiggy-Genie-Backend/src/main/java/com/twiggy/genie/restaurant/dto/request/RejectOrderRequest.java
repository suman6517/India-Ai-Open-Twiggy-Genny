package com.twiggy.genie.restaurant.dto.request;

import jakarta.validation.constraints.Size;

public record RejectOrderRequest(
        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason) {

    public RejectOrderRequest {
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }
}
