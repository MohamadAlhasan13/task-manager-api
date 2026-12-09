package com.taskmanager.api.controller;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Web-layer test with no database: the health endpoint, the security rules, CORS and the 401 format. */
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class })
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
class HealthControllerTest {

	private static final String FRONTEND = "http://localhost:5173";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void healthIsPublicAndReturnsStatusAndTimestamp() throws Exception {
		mockMvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void otherEndpointsRequireAuthenticationWithJsonError() throws Exception {
		mockMvc.perform(get("/api/projects"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.message").value("Authentication required"))
				.andExpect(jsonPath("$.path").value("/api/projects"))
				.andExpect(jsonPath("$.fieldErrors").doesNotExist());
	}

	@Test
	void invalidBearerTokenIsStillUnauthorized() throws Exception {
		mockMvc.perform(get("/api/projects").header("Authorization", "Bearer not-a-real-token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void registerAndLoginArePublic() throws Exception {
		// Not implemented until Phase 2: a public route reaches MVC and gets 404, not 401.
		for (String path : new String[] { "/api/auth/register", "/api/auth/login" }) {
			mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andExpect(status().isNotFound());
		}
	}

	@Test
	void otherAuthRoutesAreNotPublic() throws Exception {
		mockMvc.perform(get("/api/auth/login")).andExpect(status().isUnauthorized());
	}

	@Test
	void corsAllowsFrontendOrigin() throws Exception {
		mockMvc.perform(options("/api/health")
				.header("Origin", FRONTEND)
				.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", FRONTEND));
	}

	@Test
	void corsPreflightForProtectedEndpointNeedsNoToken() throws Exception {
		mockMvc.perform(options("/api/projects")
				.header("Origin", FRONTEND)
				.header("Access-Control-Request-Method", "PATCH")
				.header("Access-Control-Request-Headers", "Authorization, Content-Type"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", FRONTEND))
				.andExpect(header().string("Access-Control-Allow-Methods", containsString("PATCH")))
				.andExpect(header().string("Access-Control-Allow-Headers", containsString("Authorization")));
	}

	@Test
	void corsRejectsOtherOrigins() throws Exception {
		mockMvc.perform(options("/api/health")
				.header("Origin", "https://evil.example")
				.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isForbidden());
	}

	@Test
	void responsesCarrySecurityHeaders() throws Exception {
		mockMvc.perform(get("/api/health"))
				.andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().string("Cache-Control", containsString("no-store")));
	}

	@Test
	void corsRejectsMethodsOutsideTheAllowList() throws Exception {
		mockMvc.perform(options("/api/projects")
				.header("Origin", FRONTEND)
				.header("Access-Control-Request-Method", "PUT"))
				.andExpect(status().isForbidden());
	}

}
