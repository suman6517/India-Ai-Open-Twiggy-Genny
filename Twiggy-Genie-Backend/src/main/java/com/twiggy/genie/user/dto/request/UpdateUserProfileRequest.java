package com.twiggy.genie.user.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.twiggy.genie.enums.DietType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Updates food-preference fields only. Identity, role, status, email
 * verification and password data are not part of this contract.
 *
 * <p>PUT is a full replacement of the preference fields: omitted nullable
 * fields ({@code dietType}, {@code city}, {@code budgetLimit}) clear the stored
 * value. {@code confirmationThreshold} is required because its database column
 * is non-null.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UpdateUserProfileRequest(
        DietType dietType,

        @Size(max = 50, message = "City must not exceed 50 characters")
        String city,

        @DecimalMin(value = "0.0", message = "Budget limit must be at least 0")
        @DecimalMax(value = "99999999.99", message = "Budget limit is too large")
        BigDecimal budgetLimit,

        @NotNull(message = "Confirmation threshold is required")
        @DecimalMin(value = "0.0", message = "Confirmation threshold must be at least 0")
        @DecimalMax(value = "99999999.99", message = "Confirmation threshold is too large")
        BigDecimal confirmationThreshold) {

    public UpdateUserProfileRequest {
        city = city == null || city.isBlank() ? null : city.trim();
    }
}
