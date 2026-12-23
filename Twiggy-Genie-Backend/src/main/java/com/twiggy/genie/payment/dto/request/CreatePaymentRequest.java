package com.twiggy.genie.payment.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreatePaymentRequest(
        @NotNull(message = "Checkout ID is required")
        UUID checkoutId) {
}
