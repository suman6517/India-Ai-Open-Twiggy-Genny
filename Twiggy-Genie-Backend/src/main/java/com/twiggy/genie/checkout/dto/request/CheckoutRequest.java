package com.twiggy.genie.checkout.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CheckoutRequest(
        @NotNull(message = "Delivery address is required")
        UUID addressId) {
}
