package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * D-46: behind the hosting proxy, the rate limiter must count the client's real IP, not one the client
 * made up. A proxy appends the address it saw to {@code X-Forwarded-For}, after whatever the client sent.
 * With the production setting ({@code forward-headers-strategy: native}) the right-most, proxy-added
 * address is used, so faking the header doesn't give a fresh limit. The test client connects from
 * 127.0.0.1, which Tomcat treats as a trusted proxy, like the platform's proxy in production.
 * <p>
 * The clock is fixed in the middle of a minute: the limiter counts per clock minute, so with the real
 * clock a run that crossed a minute boundary started a fresh window and got 400 instead of 429
 * (seen once in CI on the release PR).
 */
@Import({ TestcontainersConfiguration.class, ForwardedClientIpIntegrationTest.FixedClock.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"server.forward-headers-strategy=native", "app.rate-limit.enabled=true", "app.rate-limit.auth-per-minute=2" })
@Testcontainers(disabledWithoutDocker = true)
class ForwardedClientIpIntegrationTest {

	@Value("${local.server.port}")
	private int port;

	private final HttpClient http = HttpClient.newHttpClient();

	private int login(String forwardedFor) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
				.header("Content-Type", "application/json")
				.header("X-Forwarded-For", forwardedFor)
				.POST(HttpRequest.BodyPublishers.ofString("{}"))
				.build();
		return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-12-13T10:00:30Z"), ZoneOffset.UTC);
		}

	}

	@Test
	void aFakedForwardedForDoesNotGetAroundTheLimit() throws Exception {
		// Each request claims a different address, but the proxy added the same real one: 203.0.113.7.
		assertThat(login("198.51.100.1, 203.0.113.7")).isEqualTo(400);
		assertThat(login("198.51.100.2, 203.0.113.7")).isEqualTo(400);
		assertThat(login("198.51.100.3, 203.0.113.7")).isEqualTo(429);
	}

	@Test
	void eachRealClientBehindTheProxyHasItsOwnLimit() throws Exception {
		assertThat(login("203.0.113.20")).isEqualTo(400);
		assertThat(login("203.0.113.20")).isEqualTo(400);
		assertThat(login("203.0.113.20")).isEqualTo(429);
		// Another client behind the same proxy isn't blocked by the first one.
		assertThat(login("203.0.113.21")).isEqualTo(400);
	}

}
