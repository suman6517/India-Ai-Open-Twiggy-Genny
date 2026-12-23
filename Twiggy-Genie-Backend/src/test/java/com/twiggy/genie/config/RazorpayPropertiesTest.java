package com.twiggy.genie.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RazorpayPropertiesTest {

    @Test
    void acceptsSandboxConfiguration() {
        RazorpayProperties properties = new RazorpayProperties(
                "rzp_test_example", "secret", "webhook", null);

        assertThat(properties.keyId()).isEqualTo("rzp_test_example");
        assertThat(properties.baseUrl()).isEqualTo("https://api.razorpay.com");
    }

    @Test
    void rejectsMissingCredentials() {
        assertThatThrownBy(() -> new RazorpayProperties(null, "secret", "webhook", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RAZORPAY_KEY_ID");
        assertThatThrownBy(() -> new RazorpayProperties("rzp_test_x", null, "webhook", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RAZORPAY_KEY_SECRET");
        assertThatThrownBy(() -> new RazorpayProperties("rzp_test_x", "secret", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RAZORPAY_WEBHOOK_SECRET");
    }

    @Test
    void rejectsLiveAndNonTestKeys() {
        assertThatThrownBy(() -> new RazorpayProperties(
                "rzp_live_example", "secret", "webhook", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Live Mode");
        assertThatThrownBy(() -> new RazorpayProperties(
                "not_a_test_key", "secret", "webhook", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rzp_test_");
        assertThatThrownBy(() -> new RazorpayProperties(
                "rzp_test_x", "secret", "webhook", "http://api.razorpay.com"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("base URL");
        assertThatThrownBy(() -> new RazorpayProperties(
                "rzp_test_x", "secret", "webhook", "https://attacker.example"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("base URL");
    }

    @Test
    void toStringRedactsSecrets() {
        RazorpayProperties properties = new RazorpayProperties(
                "rzp_test_example", "super-secret", "webhook-secret", null);

        assertThat(properties.toString())
                .doesNotContain("super-secret")
                .doesNotContain("webhook-secret")
                .contains("rzp_test_example");
    }
}
