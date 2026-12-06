package com.taskmanager.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

/** The signing key must be configured, base64 and at least 32 bytes, or the app doesn't start. */
class JwtConfigTest {

	private static String base64OfBytes(int length) {
		return Base64.getEncoder().encodeToString(new byte[length]);
	}

	@Test
	void acceptsA32ByteBase64Secret() {
		assertThat(JwtConfig.signingKey(base64OfBytes(32)).getEncoded()).hasSize(32);
		assertThat(JwtConfig.signingKey(base64OfBytes(64)).getAlgorithm()).isEqualTo("HmacSHA256");
	}

	@Test
	void rejectsMissingShortOrInvalidSecrets() {
		assertThatThrownBy(() -> JwtConfig.signingKey(null)).hasMessageContaining("is not set");
		assertThatThrownBy(() -> JwtConfig.signingKey("  ")).hasMessageContaining("is not set");
		assertThatThrownBy(() -> JwtConfig.signingKey(base64OfBytes(31)))
				.hasMessageContaining("at least 32 bytes, but is 31");
		assertThatThrownBy(() -> JwtConfig.signingKey("not base64 at all!"))
				.hasMessageContaining("must be base64-encoded");
	}

	@Test
	void startupFailsWithoutASecretAndSucceedsWithOne() {
		ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(JwtConfig.class);

		runner.run(context -> assertThat(context).hasFailed()
				.getFailure().rootCause().hasMessageContaining("app.jwt.secret (JWT_SECRET) is not set"));

		runner.withPropertyValues("app.jwt.secret=" + base64OfBytes(16))
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause().hasMessageContaining("at least 32 bytes"));

		runner.withPropertyValues("app.jwt.secret=" + base64OfBytes(32))
				.run(context -> assertThat(context).hasNotFailed().hasSingleBean(JwtDecoder.class)
						.hasSingleBean(JwtEncoder.class));
	}

}
