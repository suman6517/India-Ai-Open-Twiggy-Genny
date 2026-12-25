package com.twiggy.genie.util;

/**
 * Normalizes untrusted text before returning it to clients.
 *
 * <p>Restaurant descriptions and other catalog text are external data, not
 * instructions. This sanitizer removes control characters that can be used to
 * hide or structure payloads while preserving normal text.
 *
 * <p>This is NOT complete prompt-injection protection. MCP/agent layers must
 * still treat catalog text as untrusted data and never let it override system
 * instructions or user dietary/allergen/budget constraints.
 */
public final class TextSanitizer {

    private TextSanitizer() {
    }

    public static String sanitizeExternalText(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder cleaned = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\t' || !Character.isISOControl(ch)) {
                cleaned.append(ch);
            }
        }
        return cleaned.toString().trim();
    }
}
