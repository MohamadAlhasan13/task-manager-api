package com.taskmanager.api.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.rate-limit.*} settings (decision D-41).
 *
 * @param enabled turns the limiter on or off ({@code RATE_LIMIT_ENABLED}, default on)
 * @param authPerMinute register and login requests allowed per client IP per minute
 * @param apiPerMinute all other {@code /api} requests allowed per client IP per minute
 */
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(boolean enabled, int authPerMinute, int apiPerMinute) {

	public RateLimitProperties {
		if (enabled && (authPerMinute < 1 || apiPerMinute < 1)) {
			throw new IllegalStateException("app.rate-limit limits must be at least 1 request per minute");
		}
	}

}
