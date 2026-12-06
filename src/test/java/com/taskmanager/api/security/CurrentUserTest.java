package com.taskmanager.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CurrentUserTest {

	private final CurrentUser currentUser = new CurrentUser();

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	private static void authenticateWithSubject(String subject) {
		Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject(subject)
				.issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
	}

	@Test
	void returnsTheUserIdFromTheTokenSubject() {
		UUID id = UUID.randomUUID();
		authenticateWithSubject(id.toString());

		assertThat(currentUser.id()).isEqualTo(id);
	}

	@Test
	void failsWith401WhenNotAuthenticatedWithAJwt() {
		assertThatThrownBy(currentUser::id).isInstanceOf(AuthenticationCredentialsNotFoundException.class);

		SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "pw"));
		assertThatThrownBy(currentUser::id).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
	}

	@Test
	void failsWith401WhenTheSubjectIsNotAUuid() {
		authenticateWithSubject("alice@example.com");

		assertThatThrownBy(currentUser::id).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
	}

}
