package com.taskmanager.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Unit test: the filter-chain 401/403 responses use the ApiError JSON shape. */
class JsonSecurityErrorHandlerTest {

	private final JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();

	private final JsonSecurityErrorHandler handler = new JsonSecurityErrorHandler(mapper);

	@Test
	void authenticationFailureWrites401Json() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/projects");
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.commence(request, response, new BadCredentialsException("bad token details"));

		assertThat(response.getStatus()).isEqualTo(401);
		assertThat(response.getContentType()).startsWith("application/json");
		JsonNode body = mapper.readTree(response.getContentAsString());
		assertThat(body.get("status").asInt()).isEqualTo(401);
		assertThat(body.get("error").asString()).isEqualTo("Unauthorized");
		assertThat(body.get("message").asString()).isEqualTo("Authentication required");
		assertThat(body.get("path").asString()).isEqualTo("/api/projects");
		assertThat(body.has("timestamp")).isTrue();
		assertThat(response.getContentAsString()).doesNotContain("bad token details");
	}

	@Test
	void accessDeniedWrites403Json() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/projects/1");
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.handle(request, response, new AccessDeniedException("role check internals"));

		assertThat(response.getStatus()).isEqualTo(403);
		JsonNode body = mapper.readTree(response.getContentAsString());
		assertThat(body.get("status").asInt()).isEqualTo(403);
		assertThat(body.get("error").asString()).isEqualTo("Forbidden");
		assertThat(body.get("message").asString()).isEqualTo("Access denied");
		assertThat(body.get("path").asString()).isEqualTo("/api/projects/1");
		assertThat(response.getContentAsString()).doesNotContain("role check internals");
	}

}
