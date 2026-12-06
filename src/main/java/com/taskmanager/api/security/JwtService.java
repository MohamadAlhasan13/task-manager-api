package com.taskmanager.api.security;

import com.taskmanager.api.entity.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues access tokens. The subject is the user id; no other personal data goes into the token.
 * Validation is done by the {@code JwtDecoder} in {@link JwtConfig}.
 */
@Service
public class JwtService {

	private final JwtEncoder encoder;

	private final Clock clock;

	private final Duration lifetime;

	public JwtService(JwtEncoder encoder, Clock clock, JwtProperties properties) {
		this.encoder = encoder;
		this.clock = clock;
		this.lifetime = Duration.ofMinutes(properties.expirationMinutes());
	}

	public IssuedToken issue(User user) {
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(JwtConfig.ISSUER)
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plus(lifetime))
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new IssuedToken(token, lifetime.toSeconds());
	}

	/**
	 * @param value the compact JWT
	 * @param expiresInSeconds lifetime from now, as returned to the client in {@code expiresIn}
	 */
	public record IssuedToken(String value, long expiresInSeconds) {
	}

}
