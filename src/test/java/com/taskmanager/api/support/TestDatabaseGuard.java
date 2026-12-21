package com.taskmanager.api.support;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

/**
 * Stops any test from running against a real (production) database. Registered for every test
 * context through {@code META-INF/spring.factories}. When a test's Spring context starts, it fails if
 * <ul>
 * <li>the {@code prod} profile is active, or</li>
 * <li>a {@link DataSource} points anywhere other than this machine (Testcontainers and the
 * local Supabase dev database are on localhost; the Supabase cloud database is not).</li>
 * </ul>
 * Surefire also removes the production variables ({@code DB_URL}, {@code DB_PASSWORD}, ...) from the
 * test JVM (see {@code pom.xml}), so the two layers don't depend on each other. Decision D-40.
 */
public class TestDatabaseGuard implements ContextCustomizerFactory {

	@Override
	public ContextCustomizer createContextCustomizer(Class<?> testClass,
			List<ContextConfigurationAttributes> configAttributes) {
		return new Customizer();
	}

	/** Throws if the profiles or the JDBC URL could reach a production database. */
	public static void check(String[] activeProfiles, String jdbcUrl) {
		if (Arrays.stream(activeProfiles).anyMatch(profile -> profile.equalsIgnoreCase("prod"))) {
			throw new IllegalStateException(
					"Tests must not run with the 'prod' profile. Unset SPRING_PROFILES_ACTIVE before running the tests.");
		}
		if (jdbcUrl != null && !isLocal(hostOf(jdbcUrl))) {
			throw new IllegalStateException("Tests may only use a local test database (Testcontainers or the local Supabase), "
					+ "but the DataSource points to host '" + hostOf(jdbcUrl) + "'.");
		}
	}

	static String hostOf(String jdbcUrl) {
		String withoutPrefix = jdbcUrl.startsWith("jdbc:") ? jdbcUrl.substring("jdbc:".length()) : jdbcUrl;
		String host = URI.create(withoutPrefix).getHost();
		return host == null ? "" : host.toLowerCase(Locale.ROOT);
	}

	private static boolean isLocal(String host) {
		if (host.equals("localhost") || host.endsWith(".localhost")) {
			return true;
		}
		try {
			InetAddress address = InetAddress.getByName(host.replace("[", "").replace("]", ""));
			return address.isLoopbackAddress();
		}
		catch (UnknownHostException ex) {
			return false;
		}
	}

	private static final class Customizer implements ContextCustomizer {

		@Override
		public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
			context.addApplicationListener((ApplicationListener<ContextRefreshedEvent>) event -> {
				var refreshed = event.getApplicationContext();
				check(refreshed.getEnvironment().getActiveProfiles(), null);
				for (DataSource dataSource : refreshed.getBeansOfType(DataSource.class).values()) {
					try (Connection connection = dataSource.getConnection()) {
						check(refreshed.getEnvironment().getActiveProfiles(), connection.getMetaData().getURL());
					}
					catch (SQLException ex) {
						throw new IllegalStateException("Could not check the test database URL", ex);
					}
				}
			});
		}

		/** All instances are the same, so Spring can still cache and reuse test contexts. */
		@Override
		public boolean equals(Object other) {
			return other instanceof Customizer;
		}

		@Override
		public int hashCode() {
			return Customizer.class.hashCode();
		}

	}

}
