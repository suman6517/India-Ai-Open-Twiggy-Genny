package com.twiggy.genie.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RefreshRequest(
        @NotBlank(message = "Refresh token is required")
        @Size(max = 512, message = "Refresh token is too long")
        String refreshToken) {
}
