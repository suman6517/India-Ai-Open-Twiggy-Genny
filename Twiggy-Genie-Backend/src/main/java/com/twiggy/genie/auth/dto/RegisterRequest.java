package com.twiggy.genie.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/**
 * Public customer registration request.
 *
 * <p>Only these fields are accepted; unknown fields (including role or status)
 * are ignored by Jackson and can never influence account creation.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid address")
        @Size(max = 320, message = "Email must not exceed 320 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,72}$",
                message = "Password must contain uppercase, lowercase, digit and special characters")
        String password,

        @NotBlank(message = "Display name is required")
        @Size(max = 100, message = "Display name must not exceed 100 characters")
        String displayName,

        @Size(max = 20, message = "Phone must not exceed 20 characters")
        @Pattern(regexp = "^\\+?[0-9]{7,19}$",
                message = "Phone must contain 7 to 19 digits and may start with +")
        String phone) {

    public RegisterRequest {
        // Normalize before bean validation runs. The password is deliberately
        // left untouched.
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        displayName = displayName == null ? null : displayName.trim();
        phone = phone == null || phone.isBlank() ? null : phone.trim();
    }
}
