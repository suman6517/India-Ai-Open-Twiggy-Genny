package com.twiggy.genie.auth.dto;

import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import java.util.UUID;

/**
 * Safe registration response: no password hash, token hash or JTI.
 */
public record RegistrationResponse(
        UUID id,
        String email,
        String displayName,
        UserRole role,
        AccountStatus status) {
}
