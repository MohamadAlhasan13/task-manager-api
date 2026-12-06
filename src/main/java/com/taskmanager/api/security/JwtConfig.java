package com.taskmanager.api.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * JWT signing and validation with Spring Security's resource-server support (Nimbus).
 * Tokens are HS256-signed with {@code app.jwt.secret}. The decoder checks the signature, the
 * algorithm, the issuer, and that {@code exp} and {@code sub} are present and the token hasn't
 * expired (with Spring's default 60-second clock skew).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

	/** {@code iss} claim of every token this API issues; tokens with another issuer are rejected. */
	public static final String ISSUER = "task-manager-api";

	static final int MIN_SECRET_BYTES = 32;

	@Bean
	SecretKey jwtSigningKey(JwtProperties properties) {
		return signingKey(properties.secret());
	}

	/** Fails startup on a missing, non-base64 or short secret rather than signing with a weak key. */
	static SecretKey signingKey(String base64Secret) {
		if (base64Secret == null || base64Secret.isBlank()) {
			throw new IllegalStateException("app.jwt.secret (JWT_SECRET) is not set");
		}
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(base64Secret.strip());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be base64-encoded");
		}
		if (bytes.length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be at least " + MIN_SECRET_BYTES
					+ " bytes, but is " + bytes.length);
		}
		return new SecretKeySpec(bytes, "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(jwtSigningKey));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSigningKey) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<Jwt>(
				JwtValidators.createDefaultWithIssuer(ISSUER),
				new JwtClaimValidator<Object>(JwtClaimNames.EXP, Objects::nonNull),
				new JwtClaimValidator<Object>(JwtClaimNames.SUB, Objects::nonNull)));
		return decoder;
	}

	/**
	 * Reads {@code Authorization: Bearer ...}, except on the public login/register endpoints:
	 * there a stale token left in the browser must not turn a valid login into a 401.
	 */
	@Bean
	BearerTokenResolver bearerTokenResolver() {
		DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
		return request -> request.getRequestURI().startsWith("/api/auth/") ? null : header.resolve(request);
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
