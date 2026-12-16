package com.taskmanager.api.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.controller.HealthController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** The rate limiter wired into the real filter chain: it answers before Spring Security does. */
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class })
@TestPropertySource(properties = { "app.cors.allowed-origins=http://localhost:5173", "app.rate-limit.enabled=true",
		"app.rate-limit.auth-per-minute=1", "app.rate-limit.api-per-minute=2" })
class RateLimitWebTest {

	private static final String FRONTEND = "http://localhost:5173";

	private static final String EXPOSED = "Retry-After, X-RateLimit-Limit, X-RateLimit-Remaining, Location";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void tooManyLoginsGet429InTheUsualErrorFormat() throws Exception {
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.1")).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isNotFound()); // passes the limiter; no AuthController in this slice
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.1")).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"))
				.andExpect(jsonPath("$.status").value(429))
				.andExpect(jsonPath("$.message").value(RateLimitFilter.MESSAGE));
	}

	@Test
	void theLimitIsCheckedBeforeAuthentication() throws Exception {
		mockMvc.perform(get("/api/projects").with(ip("10.1.0.2"))).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/projects").with(ip("10.1.0.2"))).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/projects").with(ip("10.1.0.2"))).andExpect(status().isTooManyRequests());
	}

	@Test
	void aBrowserCanReadThe429AndHowLongToWait() throws Exception {
		// Without CORS headers on the 429, the browser would hide the whole response from the
		// frontend, and without Expose-Headers it couldn't read Retry-After.
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.4")).header("Origin", FRONTEND)
				.contentType(MediaType.APPLICATION_JSON).content("{}"));
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.4")).header("Origin", FRONTEND)
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string("Access-Control-Allow-Origin", FRONTEND))
				.andExpect(header().string("Access-Control-Expose-Headers", EXPOSED))
				.andExpect(header().exists("Retry-After"));
	}

	@Test
	void normalResponsesExposeTheRateLimitHeadersToo() throws Exception {
		mockMvc.perform(get("/api/projects").with(ip("10.1.0.5")).header("Origin", FRONTEND))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("Access-Control-Allow-Origin", FRONTEND))
				.andExpect(header().string("Access-Control-Expose-Headers", EXPOSED))
				.andExpect(header().string("X-RateLimit-Remaining", "1"));
	}

	@Test
	void anotherSiteGetsNoCorsHeadersOnThe429() throws Exception {
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.6")).contentType(MediaType.APPLICATION_JSON).content("{}"));
		mockMvc.perform(post("/api/auth/login").with(ip("10.1.0.6")).header("Origin", "https://evil.example")
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
	}

	@Test
	void healthIsNeverLimited() throws Exception {
		for (int i = 0; i < 5; i++) {
			mockMvc.perform(get("/api/health").with(ip("10.1.0.3"))).andExpect(status().isOk());
		}
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor ip(String address) {
		return request -> {
			request.setRemoteAddr(address);
			return request;
		};
	}

}
