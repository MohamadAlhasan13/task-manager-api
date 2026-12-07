package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.taskmanager.api.security.JwtConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole auth flow over real HTTP against the PostgreSQL test container:
 * register, login, /users/me, and every way a token can be rejected.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIntegrationTest {

	private final HttpClient http = HttpClient.newHttpClient();

	private final JsonMapper json = JsonMapper.builder().build();

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JwtEncoder jwtEncoder;

	/** Each test uses its own email, so tests don't depend on each other or on order. */
	private static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

	private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(body))
				.header("Content-Type", "application/json");
		if (token != null) {
			request.header("Authorization", "Bearer " + token);
		}
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> register(String name, String email, String password) throws Exception {
		return send("POST", "/api/auth/register",
				"{\"name\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(name, email, password), null);
	}

	private HttpResponse<String> login(String email, String password) throws Exception {
		return send("POST", "/api/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password),
				null);
	}

	private HttpResponse<String> me(String token) throws Exception {
		return send("GET", "/api/users/me", null, token);
	}

	private JsonNode body(HttpResponse<String> response) {
		return json.readTree(response.body());
	}

	private String signedToken(String subject, Instant issuedAt, Instant expiresAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder().issuer(JwtConfig.ISSUER).subject(subject)
				.issuedAt(issuedAt).expiresAt(expiresAt).build();
		return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	@Test
	void registerLoginAndReadOwnProfile() throws Exception {
		String email = uniqueEmail();

		HttpResponse<String> registered = register("  Alice  ", "  " + email.toUpperCase() + " ", "correct-horse-1");
		assertThat(registered.statusCode()).isEqualTo(201);
		JsonNode user = body(registered);
		assertThat(user.get("name").asString()).isEqualTo("Alice");
		assertThat(user.get("email").asString()).isEqualTo(email);
		assertThat(user.has("passwordHash")).isFalse();
		assertThat(user.has("password")).isFalse();

		HttpResponse<String> loggedIn = login(email.toUpperCase(), "correct-horse-1");
		assertThat(loggedIn.statusCode()).isEqualTo(200);
		JsonNode session = body(loggedIn);
		assertThat(session.get("tokenType").asString()).isEqualTo("Bearer");
		assertThat(session.get("expiresIn").asLong()).isEqualTo(3600);
		assertThat(session.get("user").get("id").asString()).isEqualTo(user.get("id").asString());

		HttpResponse<String> profile = me(session.get("accessToken").asString());
		assertThat(profile.statusCode()).isEqualTo(200);
		assertThat(body(profile).get("id").asString()).isEqualTo(user.get("id").asString());
		assertThat(body(profile).get("email").asString()).isEqualTo(email);
		assertThat(profile.body()).doesNotContain("password");
	}

	@Test
	void passwordsAreStoredAsBcryptHashes() throws Exception {
		String email = uniqueEmail();
		register("Alice", email, "correct-horse-1");

		String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);

		assertThat(hash).startsWith("$2").doesNotContain("correct-horse-1").hasSize(60);
	}

	@Test
	void duplicateEmailIs409IgnoringCase() throws Exception {
		String email = uniqueEmail();
		assertThat(register("Alice", email, "password-1").statusCode()).isEqualTo(201);

		HttpResponse<String> again = register("Other", email.toUpperCase(), "password-2");

		assertThat(again.statusCode()).isEqualTo(409);
		assertThat(body(again).get("message").asString()).isEqualTo("Email is already registered");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isOne();
	}

	@Test
	void invalidRegistrationIs400WithFieldErrors() throws Exception {
		HttpResponse<String> response = register("", "nope", "short");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(body(response).get("fieldErrors").propertyNames()).contains("name", "email", "password");
	}

	@Test
	void wrongPasswordAndUnknownEmailGetTheSame401() throws Exception {
		String email = uniqueEmail();
		register("Alice", email, "correct-horse-1");

		HttpResponse<String> wrongPassword = login(email, "wrong-password");
		HttpResponse<String> unknownEmail = login(uniqueEmail(), "correct-horse-1");

		assertThat(wrongPassword.statusCode()).isEqualTo(401);
		assertThat(unknownEmail.statusCode()).isEqualTo(401);
		assertThat(body(wrongPassword).get("message").asString()).isEqualTo("Invalid email or password");
		assertThat(body(unknownEmail).get("message")).isEqualTo(body(wrongPassword).get("message"));
		assertThat(wrongPassword.body()).doesNotContain("accessToken");
	}

	@Test
	void meRejectsMissingGarbageExpiredAndForeignTokens() throws Exception {
		String email = uniqueEmail();
		String userId = body(register("Alice", email, "correct-horse-1")).get("id").asString();
		Instant now = Instant.now();

		HttpResponse<String> noToken = me(null);
		assertThat(noToken.statusCode()).isEqualTo(401);
		assertThat(noToken.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
		assertThat(body(noToken).get("message").asString()).isEqualTo("Authentication required");

		assertThat(me("garbage").statusCode()).isEqualTo(401);

		String expired = signedToken(userId, now.minusSeconds(7200), now.minusSeconds(3600));
		assertThat(me(expired).statusCode()).isEqualTo(401);

		String[] valid = signedToken(userId, now, now.plusSeconds(600)).split("\\.");
		String forgedSignature = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
		assertThat(me(valid[0] + "." + valid[1] + "." + forgedSignature).statusCode()).isEqualTo(401);

		assertThat(me(String.join(".", valid)).statusCode()).isEqualTo(200);
	}

	@Test
	void aValidTokenForAUserThatDoesNotExistIs401() throws Exception {
		Instant now = Instant.now();

		HttpResponse<String> response = me(signedToken(UUID.randomUUID().toString(), now, now.plusSeconds(600)));

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(body(response).get("message").asString()).isEqualTo("Authentication required");
	}

	@Test
	void loginStillWorksWhenTheBrowserSendsAStaleToken() throws Exception {
		String email = uniqueEmail();
		register("Alice", email, "correct-horse-1");

		HttpResponse<String> response = send("POST", "/api/auth/login",
				"{\"email\":\"%s\",\"password\":\"correct-horse-1\"}".formatted(email), "expired.or.garbage");

		assertThat(response.statusCode()).isEqualTo(200);
	}

}
