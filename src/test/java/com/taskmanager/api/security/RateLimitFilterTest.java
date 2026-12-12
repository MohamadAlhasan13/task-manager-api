package com.taskmanager.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

class RateLimitFilterTest {

	private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-09T10:00:15Z"));

	private final Clock clock = new Clock() {
		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now.get();
		}
	};

	private RateLimitFilter filter(boolean enabled) {
		CorsConfiguration cors = new CorsConfiguration();
		cors.setAllowedOrigins(List.of("http://localhost:5173"));
		cors.setExposedHeaders(List.of("Retry-After", "X-RateLimit-Remaining"));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", cors);
		return new RateLimitFilter(new RateLimitProperties(enabled, 2, 3), clock, JsonMapper.builder().build(), source);
	}

	private MockHttpServletResponse sendFrom(RateLimitFilter filter, String origin) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
		request.setRemoteAddr("10.0.0.9");
		if (origin != null) {
			request.addHeader("Origin", origin);
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void the429CarriesTheCorsHeadersForAnAllowedOriginOnly() throws Exception {
		RateLimitFilter filter = filter(true);
		sendFrom(filter, "http://localhost:5173");
		sendFrom(filter, "http://localhost:5173");

		MockHttpServletResponse allowed = sendFrom(filter, "http://localhost:5173");
		assertThat(allowed.getStatus()).isEqualTo(429);
		assertThat(allowed.getHeader("Access-Control-Allow-Origin")).isEqualTo("http://localhost:5173");
		assertThat(allowed.getHeader("Access-Control-Expose-Headers")).isEqualTo("Retry-After, X-RateLimit-Remaining");
		assertThat(allowed.getHeaders("Vary")).contains("Origin");

		MockHttpServletResponse otherSite = sendFrom(filter, "https://evil.example");
		assertThat(otherSite.getStatus()).isEqualTo(429);
		assertThat(otherSite.getHeader("Access-Control-Allow-Origin")).isNull();
		assertThat(otherSite.getHeader("Access-Control-Expose-Headers")).isNull();

		MockHttpServletResponse noOrigin = sendFrom(filter, null);
		assertThat(noOrigin.getStatus()).isEqualTo(429);
		assertThat(noOrigin.getHeader("Access-Control-Allow-Origin")).isNull();
	}

	private MockHttpServletResponse send(RateLimitFilter filter, String method, String path, String ip)
			throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest(method, path);
		request.setRemoteAddr(ip);
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void loginIsLimitedPerIpWithA429AndRetryAfter() throws Exception {
		RateLimitFilter filter = filter(true);
		assertThat(send(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
		MockHttpServletResponse second = send(filter, "POST", "/api/auth/register", "10.0.0.1");
		assertThat(second.getStatus()).isEqualTo(200);
		assertThat(second.getHeader("X-RateLimit-Remaining")).isEqualTo("0");

		MockHttpServletResponse third = send(filter, "POST", "/api/auth/login", "10.0.0.1");
		assertThat(third.getStatus()).isEqualTo(429);
		assertThat(third.getHeader("Retry-After")).isEqualTo("45"); // 10:00:15 -> the window ends at 10:01:00
		assertThat(third.getContentType()).startsWith("application/json");
		assertThat(third.getContentAsString()).contains("\"status\":429", "\"error\":\"Too Many Requests\"",
				RateLimitFilter.MESSAGE, "\"path\":\"/api/auth/login\"");
	}

	@Test
	void eachIpAndEachLimitHasItsOwnCounter() throws Exception {
		RateLimitFilter filter = filter(true);
		send(filter, "POST", "/api/auth/login", "10.0.0.1");
		send(filter, "POST", "/api/auth/login", "10.0.0.1");
		assertThat(send(filter, "POST", "/api/auth/login", "10.0.0.2").getStatus()).isEqualTo(200);
		// The auth limit is used up for 10.0.0.1, but the general API limit is separate.
		assertThat(send(filter, "GET", "/api/projects", "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void otherApiRequestsUseTheHigherLimit() throws Exception {
		RateLimitFilter filter = filter(true);
		for (int i = 0; i < 3; i++) {
			assertThat(send(filter, "GET", "/api/projects", "10.0.0.1").getStatus()).isEqualTo(200);
		}
		assertThat(send(filter, "PATCH", "/api/tasks/x", "10.0.0.1").getStatus()).isEqualTo(429);
	}

	@Test
	void theCounterStartsAgainInTheNextMinuteAndOldCountersAreForgotten() throws Exception {
		RateLimitFilter filter = filter(true);
		send(filter, "POST", "/api/auth/login", "10.0.0.1");
		send(filter, "POST", "/api/auth/login", "10.0.0.1");
		send(filter, "POST", "/api/auth/login", "10.0.0.2");
		assertThat(send(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(429);

		now.set(Instant.parse("2026-12-09T10:01:00Z"));
		assertThat(send(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
		assertThat(filter.trackedClients()).isEqualTo(1);
	}

	@Test
	void healthPreflightsAndNonApiPathsAreNotCounted() throws Exception {
		RateLimitFilter filter = filter(true);
		for (int i = 0; i < 5; i++) {
			assertThat(send(filter, "GET", "/api/health", "10.0.0.1").getStatus()).isEqualTo(200);
			assertThat(send(filter, "OPTIONS", "/api/projects", "10.0.0.1").getStatus()).isEqualTo(200);
			assertThat(send(filter, "GET", "/favicon.ico", "10.0.0.1").getStatus()).isEqualTo(200);
		}
		assertThat(filter.trackedClients()).isZero();
	}

	@Test
	void disabledLimiterLetsEverythingThrough() throws Exception {
		RateLimitFilter filter = filter(false);
		for (int i = 0; i < 10; i++) {
			assertThat(send(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
		}
	}

	@Test
	void limitsBelowOneAreRefusedAtStartup() {
		assertThatThrownBy(() -> new RateLimitProperties(true, 0, 10)).isInstanceOf(IllegalStateException.class);
	}

}
