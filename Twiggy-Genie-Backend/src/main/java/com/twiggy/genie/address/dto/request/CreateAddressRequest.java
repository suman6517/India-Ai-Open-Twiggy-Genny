package com.twiggy.genie.address.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Locale;

public record CreateAddressRequest(
        @Pattern(regexp = "^(HOME|WORK|OTHER)$",
                message = "Label must be HOME, WORK or OTHER")
        String label,

        @NotBlank(message = "Address line 1 is required")
        @Size(max = 200, message = "Address line 1 must not exceed 200 characters")
        String line1,

        @Size(max = 200, message = "Address line 2 must not exceed 200 characters")
        String line2,

        @NotBlank(message = "City is required")
        @Size(max = 50, message = "City must not exceed 50 characters")
        String city,

        @Size(max = 50, message = "State must not exceed 50 characters")
        String state,

        @Size(max = 10, message = "Postal code must not exceed 10 characters")
        @Pattern(regexp = "^[0-9]{6}$", message = "Postal code must be 6 digits")
        String postalCode,

        @DecimalMin(value = "-90.0", message = "Latitude must be at least -90")
        @DecimalMax(value = "90.0", message = "Latitude must be at most 90")
        @Digits(integer = 3, fraction = 6, message = "Latitude supports at most 6 decimal places")
        BigDecimal lat,

        @DecimalMin(value = "-180.0", message = "Longitude must be at least -180")
        @DecimalMax(value = "180.0", message = "Longitude must be at most 180")
        @Digits(integer = 3, fraction = 6, message = "Longitude supports at most 6 decimal places")
        BigDecimal lng,

        @Size(max = 20, message = "Contact phone must not exceed 20 characters")
        @Pattern(regexp = "^\\+?[0-9]{7,19}$",
                message = "Contact phone must contain 7 to 19 digits and may start with +")
        String contactPhone,

        boolean isDefault) {

    public CreateAddressRequest {
        label = normalizeLabel(label);
        line1 = normalize(line1);
        line2 = normalize(line2);
        city = normalize(city);
        state = normalize(state);
        postalCode = normalize(postalCode);
        contactPhone = normalize(contactPhone);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalizeLabel(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
