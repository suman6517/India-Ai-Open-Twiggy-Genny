package com.twiggy.genie.restaurant.dto.request;

import com.twiggy.genie.enums.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(
        @NotNull(message = "Status is required")
        OrderStatus status) {
}
