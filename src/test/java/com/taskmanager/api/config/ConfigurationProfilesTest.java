package com.taskmanager.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Guards the separation between shared, local and production configuration:
 * the shared file has no database settings, local has safe defaults,
 * and prod takes everything from environment variables with no fallback.
 */
class ConfigurationProfilesTest {

	@Test
	void sharedConfigurationHasNoDatabaseConnection() throws IOException {
		Map<String, Object> base = load("application.yml");

		assertThat(base).doesNotContainKeys("spring.datasource.url", "spring.datasource.username",
				"spring.datasource.password");
		assertThat(base.get("spring.profiles.default")).isEqualTo("local");
		assertThat(base).doesNotContainKey("app.jwt.secret");
		assertThat(base.get("app.jwt.expiration-minutes")).isEqualTo("${JWT_EXPIRATION_MINUTES:60}");
	}

	@Test
	void localProfileUsesTheDockerComposeDatabase() throws IOException {
		Map<String, Object> local = load("application-local.yml");

		assertThat(local.get("spring.datasource.url").toString()).contains("localhost:5433/taskmanager");
		// Must not read the generic DB_* variables, which may belong to other projects on the machine.
		assertThat(local.values()).noneMatch(v -> v.toString().contains("${DB_"));
		// The development signing key never comes from the production variable.
		assertThat(local.get("app.jwt.secret").toString()).startsWith("${LOCAL_JWT_SECRET:");
		assertThat(local.values()).noneMatch(v -> v.toString().contains("${JWT_SECRET"));
	}

	@Test
	void prodProfileRequiresEnvironmentVariablesWithoutDefaults() throws IOException {
		Map<String, Object> prod = load("application-prod.yml");

		assertThat(prod.get("spring.datasource.url")).hasToString("${DB_URL}");
		assertThat(prod.get("spring.datasource.username")).hasToString("${DB_USERNAME}");
		assertThat(prod.get("spring.datasource.password")).hasToString("${DB_PASSWORD}");
		assertThat(prod.get("app.cors.allowed-origins")).hasToString("${FRONTEND_ORIGIN}");
		assertThat(prod.get("app.jwt.secret")).hasToString("${JWT_SECRET}");
		// D-46: Tomcat's RemoteIpValve, not Spring's ForwardedHeaderFilter, which trusts the client's
		// own left-most X-Forwarded-For value (see ForwardedClientIpIntegrationTest).
		assertThat(prod.get("server.forward-headers-strategy")).hasToString("native");
	}

	private static Map<String, Object> load(String file) throws IOException {
		List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
		Map<String, Object> values = new HashMap<>();
		for (PropertySource<?> source : sources) {
			EnumerablePropertySource<?> enumerable = (EnumerablePropertySource<?>) source;
			for (String name : enumerable.getPropertyNames()) {
				values.put(name, enumerable.getProperty(name).toString());
			}
		}
		return values;
	}

}
