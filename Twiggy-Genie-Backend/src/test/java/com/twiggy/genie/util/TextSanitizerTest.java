package com.twiggy.genie.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextSanitizerTest {

    @Test
    void removesControlCharactersButKeepsNormalText() {
        String input = "Hello\u0000 world\u0007!\nSecond line\tok";
        assertThat(TextSanitizer.sanitizeExternalText(input))
                .isEqualTo("Hello world!\nSecond line\tok");
    }

    @Test
    void trimsAndHandlesNull() {
        assertThat(TextSanitizer.sanitizeExternalText("  hi  ")).isEqualTo("hi");
        assertThat(TextSanitizer.sanitizeExternalText(null)).isNull();
    }
}
