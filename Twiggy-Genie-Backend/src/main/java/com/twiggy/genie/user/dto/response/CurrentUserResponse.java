package com.twiggy.genie.user.dto.response;

import com.twiggy.genie.enums.DietType;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Current account summary plus food preferences. Credentials, roles, status,
 * email-verification state and password hashes are deliberately excluded.
 */
public record CurrentUserResponse(
        UUID id,
        String email,
        String displayName,
        String phone,
        DietType dietType,
        String city,
        BigDecimal budgetLimit,
        BigDecimal confirmationThreshold) {
}
