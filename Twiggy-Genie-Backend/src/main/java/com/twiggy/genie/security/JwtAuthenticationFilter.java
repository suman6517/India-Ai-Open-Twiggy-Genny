package com.twiggy.genie.security;

import com.twiggy.genie.enums.UserRole;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates requests carrying a valid {@code Authorization: Bearer <JWT>}
 * header. Signature, expiry and issuer validation are delegated to the
 * existing {@link JwtDecoder}; this filter only maps validated claims to a
 * Spring Security authentication.
 */
@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Set<String> SUPPORTED_ROLES = Set.of(
            UserRole.ROLE_CUSTOMER.name(),
            UserRole.ROLE_ADMIN.name());

    private final JwtDecoder jwtDecoder;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader(AUTHORIZATION_HEADER);
        if (authorization == null
                || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Jwt jwt = jwtDecoder.decode(token);
            UUID userId = extractUserId(jwt);
            List<SimpleGrantedAuthority> authorities = extractAuthorities(jwt);

            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(userId, null, authorities);
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            }
        } catch (JwtException | IllegalArgumentException ex) {
            // Never expose parsing/validation details or the token itself.
            SecurityContextHolder.clearContext();
            log.debug("Rejected bearer token: {}", ex.getClass().getSimpleName());
        }

        filterChain.doFilter(request, response);
    }

    private UUID extractUserId(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("JWT subject is missing");
        }
        return UUID.fromString(subject);
    }

    private List<SimpleGrantedAuthority> extractAuthorities(Jwt jwt) {
        Object claim = jwt.getClaims().get("roles");
        if (!(claim instanceof List<?> roles) || roles.isEmpty()) {
            throw new IllegalArgumentException("JWT roles claim is missing or invalid");
        }
        Set<String> validatedRoles = new LinkedHashSet<>();
        for (Object role : roles) {
            if (!(role instanceof String roleName) || !SUPPORTED_ROLES.contains(roleName)) {
                throw new IllegalArgumentException("JWT roles claim contains an unsupported role");
            }
            validatedRoles.add(roleName);
        }
        return validatedRoles.stream().map(SimpleGrantedAuthority::new).toList();
    }
}
