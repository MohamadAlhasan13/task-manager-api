package com.taskmanager.api.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checks that {@link GlobalExceptionHandler} keeps the correct status code for every kind of
 * error and always answers with the {@link ApiError} JSON shape.
 */
@WebMvcTest(GlobalExceptionHandlerTest.ThrowingController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, GlobalExceptionHandlerTest.ThrowingController.class })
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@WithMockUser
class GlobalExceptionHandlerTest {

	@Autowired
	private MockMvc mockMvc;

	record CreateRequest(@NotBlank String title) {
	}

	/** Test-only endpoints that trigger each kind of error. */
	@RestController
	@RequestMapping("/api/test")
	static class ThrowingController {

		@PostMapping("/items")
		String create(@Valid @RequestBody CreateRequest request) {
			return request.title();
		}

		@GetMapping("/numbers")
		int number(@RequestParam("n") @Min(1) int n) {
			return n;
		}

		@GetMapping("/status/{code}")
		String status(@PathVariable("code") int code) {
			throw new ResponseStatusException(HttpStatusCode.valueOf(code), code == 404 ? "Project not found" : null);
		}

		@GetMapping("/denied")
		String denied() {
			throw new AccessDeniedException("internal rule name");
		}

		@GetMapping("/unauthenticated")
		String unauthenticated() {
			throw new InsufficientAuthenticationException("token expired");
		}

		@GetMapping("/stale")
		String stale() {
			throw new ObjectOptimisticLockingFailureException("com.taskmanager.api.entity.Task", "row id 42");
		}

		@GetMapping("/boom")
		String boom() {
			throw new IllegalStateException("SELECT * FROM users -- secret internals");
		}

	}

	@Test
	void validationErrorReturns400WithFieldErrors() throws Exception {
		mockMvc.perform(post("/api/test/items").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.path").value("/api/test/items"))
				.andExpect(jsonPath("$.timestamp").exists())
				.andExpect(jsonPath("$.fieldErrors.title").exists());
	}

	@Test
	void concurrentUpdateReturns409WithoutInternals() throws Exception {
		mockMvc.perform(get("/api/test/stale"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(GlobalExceptionHandler.CHANGED_CONCURRENTLY));
	}

	@Test
	void malformedJsonReturns400() throws Exception {
		mockMvc.perform(post("/api/test/items").contentType(MediaType.APPLICATION_JSON).content("{not json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed request body"))
				.andExpect(jsonPath("$.fieldErrors").doesNotExist());
	}

	@Test
	void unsupportedContentTypeReturns415() throws Exception {
		mockMvc.perform(post("/api/test/items").contentType(MediaType.TEXT_PLAIN).content("hello"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.status").value(415))
				.andExpect(jsonPath("$.message").value("Unsupported content type"));
	}

	@Test
	void wrongMethodReturns405WithAllowHeader() throws Exception {
		mockMvc.perform(put("/api/test/items").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(header().string("Allow", containsString("POST")))
				.andExpect(jsonPath("$.status").value(405))
				.andExpect(jsonPath("$.message").value("Method PUT is not supported here"));
	}

	@Test
	void missingParameterReturns400() throws Exception {
		mockMvc.perform(get("/api/test/numbers"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Missing required parameter 'n'"));
	}

	@Test
	void mistypedParameterReturns400() throws Exception {
		mockMvc.perform(get("/api/test/numbers").param("n", "abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid value for parameter 'n'"));
	}

	@Test
	void parameterConstraintViolationReturns400WithFieldErrors() throws Exception {
		mockMvc.perform(get("/api/test/numbers").param("n", "0"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors.n").exists());
	}

	@Test
	void responseStatusExceptionKeepsStatusAndReason() throws Exception {
		mockMvc.perform(get("/api/test/status/404"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value("Not Found"))
				.andExpect(jsonPath("$.message").value("Project not found"));
	}

	@Test
	void conflictStatusIsPreserved() throws Exception {
		mockMvc.perform(get("/api/test/status/409"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Conflict"));
	}

	@Test
	void nonStandardStatusCodeDoesNotBecome500() throws Exception {
		mockMvc.perform(get("/api/test/status/499"))
				.andExpect(status().is(499))
				.andExpect(jsonPath("$.status").value(499))
				.andExpect(jsonPath("$.error").value("HTTP 499"));
	}

	@Test
	void accessDeniedInsideControllerReturns403() throws Exception {
		mockMvc.perform(get("/api/test/denied"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Access denied"))
				.andExpect(content().string(not(containsString("internal rule name"))));
	}

	@Test
	void authenticationErrorInsideControllerReturns401() throws Exception {
		mockMvc.perform(get("/api/test/unauthenticated"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void unknownRouteReturns404() throws Exception {
		mockMvc.perform(get("/api/test/does-not-exist"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Resource not found"));
	}

	@Test
	void unexpectedErrorReturns500WithoutLeakingDetails() throws Exception {
		mockMvc.perform(get("/api/test/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.status").value(500))
				.andExpect(jsonPath("$.message").value("Unexpected error"))
				.andExpect(content().string(not(containsString("SELECT"))));
	}

}
