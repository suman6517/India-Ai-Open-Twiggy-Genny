package com.twiggy.genie.dto.response;

/**
 * Standard success envelope for REST responses.
 */
public record ApiResponse<T>(boolean success, String message, T data) {

    public static <T> ApiResponse<T> success(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }
}
