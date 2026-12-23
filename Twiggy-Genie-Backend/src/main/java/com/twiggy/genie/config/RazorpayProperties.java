package com.twiggy.genie.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Razorpay sandbox configuration. Live-mode keys are rejected at startup.
 */
@ConfigurationProperties(prefix = "razorpay")
public record RazorpayProperties(
        String keyId,
        String keySecret,
        String webhookSecret,
        String baseUrl) {

    public RazorpayProperties {
        keyId = keyId == null ? "" : keyId.trim();
        keySecret = keySecret == null ? "" : keySecret.trim();
        webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        baseUrl = baseUrl == null || baseUrl.isBlank()
                ? "https://api.razorpay.com"
                : baseUrl.trim();

        if (keyId.isEmpty()) {
            throw new IllegalArgumentException(
                    "RAZORPAY_KEY_ID must be configured with Razorpay Test Mode credentials");
        }
        if (keyId.toLowerCase(Locale.ROOT).startsWith("rzp_live_")) {
            throw new IllegalArgumentException(
                    "Razorpay Live Mode credentials are not allowed; use rzp_test_ credentials");
        }
        if (!keyId.startsWith("rzp_test_")) {
            throw new IllegalArgumentException(
                    "Razorpay key must be a Test Mode key starting with rzp_test_");
        }
        if (keySecret.isEmpty()) {
            throw new IllegalArgumentException("RAZORPAY_KEY_SECRET must be configured");
        }
        if (webhookSecret.isEmpty()) {
            throw new IllegalArgumentException("RAZORPAY_WEBHOOK_SECRET must be configured");
        }
        if (!"https://api.razorpay.com".equals(baseUrl)) {
            throw new IllegalArgumentException(
                    "Razorpay base URL must be https://api.razorpay.com");
        }
    }

    @Override
    public String toString() {
        return "RazorpayProperties[keyId=" + keyId
                + ", keySecret=<redacted>, webhookSecret=<redacted>"
                + ", baseUrl=" + baseUrl + "]";
    }
}
