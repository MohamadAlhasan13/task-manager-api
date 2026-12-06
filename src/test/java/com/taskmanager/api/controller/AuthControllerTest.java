package com.taskmanager.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.dto.LoginRequest;
import com.taskmanager.api.dto.LoginResponse;
import com.taskmanager.api.dto.RegisterRequest;
import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.service.AuthService;
import com.taskmanager.api.service.UserService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Web layer of the auth endpoints: status codes, validation, JSON shape and security rules. */
@WebMvcTest({ AuthController.class, UserController.class })
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, CurrentUser.class })
class AuthControllerTest {

	private static final UUID USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

	private static final UserResponse ALICE = new UserResponse(USER_ID, "Alice", "alice@example.com",
			Instant.parse("2026-12-06T10:00:00Z"));

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AuthService authService;

	@MockitoBean
	private UserService userService;

	private ResultActions postJson(String path, String json) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	// ---- register ----

	@Test
	void registerReturns201WithTheUserAndNoPasswordData() throws Exception {
		when(authService.register(any())).thenReturn(ALICE);

		postJson("/api/auth/register", """
				{"name":"  Alice ","email":" Alice@Example.COM","password":"s3cret-password"}""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(USER_ID.toString()))
				.andExpect(jsonPath("$.name").value("Alice"))
				.andExpect(jsonPath("$.email").value("alice@example.com"))
				.andExpect(jsonPath("$.createdAt").value("2026-12-06T10:00:00Z"))
				.andExpect(jsonPath("$.password").doesNotExist())
				.andExpect(jsonPath("$.passwordHash").doesNotExist());

		ArgumentCaptor<RegisterRequest> request = ArgumentCaptor.forClass(RegisterRequest.class);
		verify(authService).register(request.capture());
		assertThat(request.getValue().name()).isEqualTo("Alice");
		assertThat(request.getValue().email()).isEqualTo("alice@example.com");
		assertThat(request.getValue().password()).isEqualTo("s3cret-password");
		assertThat(request.getValue().toString()).doesNotContain("s3cret-password");
	}

	@Test
	void registerValidatesEveryField() throws Exception {
		postJson("/api/auth/register", """
				{"name":"  ","email":"not-an-email","password":"short"}""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors.name").exists())
				.andExpect(jsonPath("$.fieldErrors.email").exists())
				.andExpect(jsonPath("$.fieldErrors.password").exists());

		postJson("/api/auth/register", "{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.name").exists())
				.andExpect(jsonPath("$.fieldErrors.email").exists())
				.andExpect(jsonPath("$.fieldErrors.password").exists());

		postJson("/api/auth/register", """
				{"name":"%s","email":"a@example.com","password":"%s"}""".formatted("n".repeat(101), "p".repeat(73)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.name").exists())
				.andExpect(jsonPath("$.fieldErrors.password").exists());

		verify(authService, never()).register(any());
	}

	@Test
	void registerRejectsPasswordsOver72BytesEvenWhenUnder72Characters() throws Exception {
		// 37 characters but 74 bytes in UTF-8: BCrypt would silently ignore the end.
		postJson("/api/auth/register", """
				{"name":"Alice","email":"alice@example.com","password":"%s"}""".formatted("é".repeat(37)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.password").value("must be at most 72 bytes"));

		verify(authService, never()).register(any());
	}

	@Test
	void registerWithATakenEmailIs409() throws Exception {
		when(authService.register(any())).thenThrow(new ConflictException("Email is already registered"));

		postJson("/api/auth/register", """
				{"name":"Alice","email":"alice@example.com","password":"password1"}""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value("Email is already registered"))
				.andExpect(jsonPath("$.path").value("/api/auth/register"));
	}

	@Test
	void malformedJsonIs400() throws Exception {
		postJson("/api/auth/register", "{\"name\":")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed request body"));
	}

	// ---- login ----

	@Test
	void loginReturnsTheBearerTokenAndTheUser() throws Exception {
		when(authService.login(any())).thenReturn(LoginResponse.bearer("jwt-value", 3600, ALICE));

		postJson("/api/auth/login", """
				{"email":"Alice@Example.com","password":"password1"}""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").value("jwt-value"))
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresIn").value(3600))
				.andExpect(jsonPath("$.user.email").value("alice@example.com"))
				.andExpect(jsonPath("$.user.passwordHash").doesNotExist());

		ArgumentCaptor<LoginRequest> request = ArgumentCaptor.forClass(LoginRequest.class);
		verify(authService).login(request.capture());
		assertThat(request.getValue().email()).isEqualTo("alice@example.com");
	}

	@Test
	void loginWithBadCredentialsIs401WithTheGenericMessage() throws Exception {
		when(authService.login(any())).thenThrow(new UnauthorizedException("Invalid email or password"));

		postJson("/api/auth/login", """
				{"email":"alice@example.com","password":"wrong"}""")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.message").value("Invalid email or password"));
	}

	@Test
	void loginRequiresEmailAndPassword() throws Exception {
		postJson("/api/auth/login", """
				{"email":" ","password":""}""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.email").exists())
				.andExpect(jsonPath("$.fieldErrors.password").exists());

		verify(authService, never()).login(any());
	}

	@Test
	void aStaleTokenDoesNotBlockLogin() throws Exception {
		when(authService.login(any())).thenReturn(LoginResponse.bearer("jwt-value", 3600, ALICE));

		mockMvc.perform(post("/api/auth/login").header("Authorization", "Bearer expired-or-garbage")
				.contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"alice@example.com\",\"password\":\"p\"}"))
				.andExpect(status().isOk());
	}

	// ---- /api/users/me ----

	@Test
	void meReturnsTheUserFromTheTokenSubject() throws Exception {
		when(userService.get(USER_ID)).thenReturn(ALICE);

		mockMvc.perform(get("/api/users/me").with(jwt().jwt(token -> token.subject(USER_ID.toString()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(USER_ID.toString()))
				.andExpect(jsonPath("$.email").value("alice@example.com"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());
	}

	@Test
	void meWithoutATokenIs401WithBearerChallenge() throws Exception {
		mockMvc.perform(get("/api/users/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", "Bearer"))
				.andExpect(jsonPath("$.message").value("Authentication required"))
				.andExpect(jsonPath("$.path").value("/api/users/me"));

		mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer not-a-jwt"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Authentication required"));

		verify(userService, never()).get(any());
	}

	@Test
	void meForAUserThatNoLongerExistsIs401() throws Exception {
		when(userService.get(USER_ID)).thenThrow(new UnauthorizedException("Authentication required"));

		mockMvc.perform(get("/api/users/me").with(jwt().jwt(token -> token.subject(USER_ID.toString()))))
				.andExpect(status().isUnauthorized());
	}

}
