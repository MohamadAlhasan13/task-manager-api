package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.LoginRequest;
import com.taskmanager.api.dto.LoginResponse;
import com.taskmanager.api.dto.RegisterRequest;
import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.mapper.UserMapper;
import com.taskmanager.api.repository.UserRepository;
import com.taskmanager.api.security.JwtService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** Unit test with Mockito: registration and login rules, no database or Spring context. */
class AuthServiceTest {

	private static final String DUMMY_HASH = "$2a$10$dummy";

	private final UserRepository users = mock(UserRepository.class);

	private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

	private final JwtService jwtService = mock(JwtService.class);

	private AuthService authService;

	@BeforeEach
	void setUp() {
		when(passwordEncoder.encode(anyString())).thenReturn(DUMMY_HASH);
		authService = new AuthService(users, passwordEncoder, jwtService, new UserMapper());
	}

	private static User storedUser(String email, String hash) {
		User user = new User("Alice", email, hash);
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	// ---- register ----

	@Test
	void registerStoresANormalizedEmailAndTheHashNeverThePassword() {
		when(passwordEncoder.encode("s3cret-password")).thenReturn("$2a$10$realhash");
		when(users.saveAndFlush(any(User.class))).thenAnswer(call -> {
			User saved = call.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
			return saved;
		});

		UserResponse response = authService.register(
				new RegisterRequest("  Alice  ", "  Alice@Example.COM ", "s3cret-password"));

		ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
		verify(users).saveAndFlush(saved.capture());
		assertThat(saved.getValue().getEmail()).isEqualTo("alice@example.com");
		assertThat(saved.getValue().getName()).isEqualTo("Alice");
		assertThat(saved.getValue().getPasswordHash()).isEqualTo("$2a$10$realhash");
		assertThat(response.email()).isEqualTo("alice@example.com");
		assertThat(response.id()).isNotNull();
		verify(users).existsByEmail("alice@example.com");
	}

	@Test
	void registerRejectsATakenEmailWith409() {
		when(users.existsByEmail("alice@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register(new RegisterRequest("Alice", "ALICE@example.com", "password1")))
				.isInstanceOf(ConflictException.class)
				.satisfies(ex -> assertThat(((ConflictException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT))
				.hasMessageContaining("Email is already registered");
		verify(users, never()).saveAndFlush(any());
	}

	@Test
	void registerTurnsAUniqueConstraintRaceInto409() {
		when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
				"duplicate key value violates unique constraint \"uq_users_email\""));

		assertThatThrownBy(() -> authService.register(new RegisterRequest("Alice", "alice@example.com", "password1")))
				.isInstanceOf(ConflictException.class);
	}

	@Test
	void registerRethrowsOtherDatabaseErrors() {
		DataIntegrityViolationException other = new DataIntegrityViolationException("ck_users_name_not_blank");
		when(users.saveAndFlush(any(User.class))).thenThrow(other);

		assertThatThrownBy(() -> authService.register(new RegisterRequest("Alice", "alice@example.com", "password1")))
				.isSameAs(other);
	}

	// ---- login ----

	@Test
	void loginReturnsABearerTokenAndTheUser() {
		User alice = storedUser("alice@example.com", "$2a$10$alice");
		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
		when(passwordEncoder.matches("password1", "$2a$10$alice")).thenReturn(true);
		when(jwtService.issue(alice)).thenReturn(new JwtService.IssuedToken("jwt-value", 3600));

		LoginResponse response = authService.login(new LoginRequest(" Alice@Example.com", "password1"));

		assertThat(response.accessToken()).isEqualTo("jwt-value");
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.expiresIn()).isEqualTo(3600);
		assertThat(response.user().id()).isEqualTo(alice.getId());
		assertThat(response.user().email()).isEqualTo("alice@example.com");
	}

	@Test
	void loginWithAWrongPasswordIs401AndIssuesNoToken() {
		User alice = storedUser("alice@example.com", "$2a$10$alice");
		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
		when(passwordEncoder.matches("wrong-password", "$2a$10$alice")).thenReturn(false);

		assertThatThrownBy(() -> authService.login(new LoginRequest("alice@example.com", "wrong-password")))
				.isInstanceOf(UnauthorizedException.class)
				.hasMessageContaining(AuthService.INVALID_CREDENTIALS);
		verify(jwtService, never()).issue(any());
	}

	@Test
	void loginWithAnUnknownEmailGivesTheSameErrorAndStillChecksAHash() {
		when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "password1")))
				.isInstanceOf(UnauthorizedException.class)
				.hasMessageContaining(AuthService.INVALID_CREDENTIALS);
		// Same work as a wrong password, so response time doesn't reveal unknown emails.
		verify(passwordEncoder).matches(eq("password1"), eq(DUMMY_HASH));
		verify(jwtService, never()).issue(any());
	}

	@Test
	void loginWithAPasswordLongerThan72BytesIs401WithoutCallingBcrypt() {
		User alice = storedUser("alice@example.com", "$2a$10$alice");
		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));

		assertThatThrownBy(() -> authService.login(new LoginRequest("alice@example.com", "é".repeat(37))))
				.isInstanceOf(UnauthorizedException.class);
		verify(passwordEncoder, never()).matches(anyString(), anyString());
	}

}
