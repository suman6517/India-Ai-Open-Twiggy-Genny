package com.twiggy.genie.security;

import java.util.List;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only protected endpoint used to verify JWT authentication. It lives in
 * test sources and is never packaged in the production jar.
 */
@RestController
@RequestMapping("/api/v1/test")
public class ProtectedTestEndpoint {

    private final CurrentUserService currentUserService;

    public ProtectedTestEndpoint(CurrentUserService currentUserService) {
        this.currentUserService = currentUserService;
    }

    @GetMapping("/protected")
    public Map<String, Object> protectedEndpoint(Authentication authentication) {
        List<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
        return Map.of(
                "userId", currentUserService.requireUserId().toString(),
                "principal", authentication.getPrincipal().toString(),
                "authorities", authorities);
    }
}
