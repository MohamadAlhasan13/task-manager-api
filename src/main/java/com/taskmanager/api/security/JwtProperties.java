package com.taskmanager.api.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.jwt.*} settings.
 *
 * @param secret base64-encoded HMAC key, at least 32 bytes ({@code JWT_SECRET} in prod)
 * @param expirationMinutes access-token lifetime ({@code JWT_EXPIRATION_MINUTES}, default 60)
 */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, long expirationMinutes) {
}
