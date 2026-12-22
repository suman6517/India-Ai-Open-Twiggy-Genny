package com.twiggy.genie.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * Standard error envelope. Internal exception details are never exposed.
 */
public record ApiErrorResponse(
        boolean success,
        String message,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, String> errors) {

    public static ApiErrorResponse error(String message) {
        return new ApiErrorResponse(false, message, Map.of());
    }

    public static ApiErrorResponse validation(String message, Map<String, String> errors) {
        return new ApiErrorResponse(false, message, errors);
    }
}
