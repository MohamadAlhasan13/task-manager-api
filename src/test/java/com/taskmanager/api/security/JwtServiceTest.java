package com.taskmanager.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.taskmanager.api.entity.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.util.ReflectionTestUtils;

/** Token issuing, and the validation rules of the decoder the security filter uses. */
class JwtServiceTest {

	private static final String SECRET = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

	private final JwtConfig config = new JwtConfig();

	private final SecretKey key = JwtConfig.signingKey(SECRET);

	private final JwtEncoder encoder = config.jwtEncoder(key);

	private final JwtDecoder decoder = config.jwtDecoder(key);

	private final UUID userId = UUID.randomUUID();

	private User user() {
		User user = new User("Alice", "alice@example.com", "$2a$10$hash");
		ReflectionTestUtils.setField(user, "id", userId);
		return user;
	}

	private JwtService serviceAt(Instant now) {
		return new JwtService(encoder, Clock.fixed(now, ZoneOffset.UTC), new JwtProperties(SECRET, 60));
	}

	private String sign(JwtClaimsSet claims) {
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	@Test
	void issuesAnHs256TokenForTheUserThatExpiresAfterTheConfiguredLifetime() {
		Instant now = Instant.now().minusSeconds(5).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

		JwtService.IssuedToken token = serviceAt(now).issue(user());
		Jwt jwt = decoder.decode(token.value());

		assertThat(token.expiresInSeconds()).isEqualTo(3600);
		assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
		assertThat(jwt.getSubject()).isEqualTo(userId.toString());
		assertThat(jwt.getClaimAsString("iss")).isEqualTo(JwtConfig.ISSUER);
		assertThat(jwt.getIssuedAt()).isEqualTo(now);
		assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofMinutes(60)));
		// Only what's needed: no email, name or password data in the token.
		assertThat(jwt.getClaims()).containsOnlyKeys("iss", "sub", "iat", "exp");
	}

	@Test
	void rejectsAnExpiredToken() {
		String expired = serviceAt(Instant.now().minus(Duration.ofHours(2))).issue(user()).value();

		assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(BadJwtException.class)
				.hasMessageContaining("expired");
	}

	@Test
	void rejectsATokenWhosePayloadWasChanged() {
		String[] parts = serviceAt(Instant.now()).issue(user()).value().split("\\.");
		String otherPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
				("{\"iss\":\"task-manager-api\",\"sub\":\"" + UUID.randomUUID() + "\",\"exp\":4102444800}").getBytes());

		assertThatThrownBy(() -> decoder.decode(parts[0] + "." + otherPayload + "." + parts[2]))
				.isInstanceOf(BadJwtException.class);
	}

	@Test
	void rejectsATokenSignedWithAnotherKey() {
		SecretKey otherKey = JwtConfig.signingKey(Base64.getEncoder().encodeToString(new byte[32]));
		String foreign = new JwtService(config.jwtEncoder(otherKey), Clock.systemUTC(), new JwtProperties(SECRET, 60))
				.issue(user()).value();

		assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(BadJwtException.class);
	}

	@Test
	void rejectsAnUnsignedToken() {
		String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
		String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
				("{\"iss\":\"task-manager-api\",\"sub\":\"" + userId + "\",\"exp\":4102444800}").getBytes());

		assertThatThrownBy(() -> decoder.decode(header + "." + payload + ".")).isInstanceOf(BadJwtException.class);
	}

	@Test
	void rejectsAnotherIssuerOrMissingExpiryOrSubject() {
		Instant now = Instant.now();
		String otherIssuer = sign(JwtClaimsSet.builder().issuer("someone-else").subject(userId.toString())
				.issuedAt(now).expiresAt(now.plusSeconds(600)).build());
		String noExpiry = sign(JwtClaimsSet.builder().issuer(JwtConfig.ISSUER).subject(userId.toString())
				.issuedAt(now).build());
		String noSubject = sign(JwtClaimsSet.builder().issuer(JwtConfig.ISSUER)
				.issuedAt(now).expiresAt(now.plusSeconds(600)).build());

		assertThatThrownBy(() -> decoder.decode(otherIssuer)).isInstanceOf(BadJwtException.class);
		assertThatThrownBy(() -> decoder.decode(noExpiry)).isInstanceOf(BadJwtException.class);
		assertThatThrownBy(() -> decoder.decode(noSubject)).isInstanceOf(BadJwtException.class);
	}

	@Test
	void rejectsGarbage() {
		assertThatThrownBy(() -> decoder.decode("not-a-jwt")).isInstanceOf(BadJwtException.class);
	}

}
