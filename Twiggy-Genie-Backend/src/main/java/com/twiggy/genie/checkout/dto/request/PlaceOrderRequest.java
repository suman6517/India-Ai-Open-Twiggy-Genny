package com.twiggy.genie.checkout.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record PlaceOrderRequest(
        @NotNull(message = "Delivery address is required")
        UUID addressId,

        @NotNull(message = "Confirmation ID is required")
        UUID confirmationId,

        @NotNull(message = "Explicit confirmation is required")
        @AssertTrue(message = "Explicit confirmation is required")
        Boolean confirm) {
}
