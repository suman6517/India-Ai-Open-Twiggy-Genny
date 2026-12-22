package com.twiggy.genie.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT configuration. The secret is supplied through {@code JWT_SECRET} and is
 * never committed; only its environment placeholder exists in YAML.
 */
@ConfigurationProperties(prefix = "twiggy.security.jwt")
public record JwtProperties(
        String secret,
        String issuer,
        Duration accessTokenExpiration,
        Duration refreshTokenExpiration) {

    public JwtProperties {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("JWT issuer must be configured");
        }
        if (accessTokenExpiration == null || accessTokenExpiration.isZero()
                || accessTokenExpiration.isNegative()) {
            throw new IllegalArgumentException("JWT access-token expiration must be positive");
        }
        if (refreshTokenExpiration == null || refreshTokenExpiration.isZero()
                || refreshTokenExpiration.isNegative()) {
            throw new IllegalArgumentException("JWT refresh-token expiration must be positive");
        }
    }
}
