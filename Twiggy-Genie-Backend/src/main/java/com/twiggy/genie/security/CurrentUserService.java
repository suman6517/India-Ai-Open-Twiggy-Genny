package com.twiggy.genie.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Resolves the authenticated user from Spring Security's context.
 *
 * <p>The JWT filter stores the user UUID as the authentication principal, so
 * this service performs no database query.
 */
@Service
public class CurrentUserService {

    public Optional<UUID> userId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID userId)) {
            return Optional.empty();
        }
        return Optional.of(userId);
    }

    public UUID requireUserId() {
        return userId().orElseThrow(() ->
                new AccessDeniedException("Authenticated user is required"));
    }
}
