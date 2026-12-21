package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end test of the real application (security, MVC, JPA, Flyway) on a random port,
 * against a throwaway PostgreSQL container, which is the spec's "separate PostgreSQL test database".
 * Skipped when Docker is not running.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class TaskManagerApiApplicationTests {

	private final HttpClient http = HttpClient.newHttpClient();

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private Flyway flyway;

	@Test
	void usesTheTestContainerNotTheDevelopmentDatabase() throws Exception {
		try (var connection = dataSource.getConnection()) {
			String url = connection.getMetaData().getURL();
			assertThat(url).startsWith("jdbc:postgresql://").doesNotContain(":54322/");
		}
		assertThat(new JdbcTemplate(dataSource).queryForObject("select 1", Integer.class)).isEqualTo(1);
	}

	@Test
	void flywayValidatedTheSchema() {
		assertThat(flyway.info().pending()).isEmpty();
	}

	@Test
	void healthEndpointIsPublic() throws Exception {
		HttpResponse<String> response = get("/api/health");
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"");
	}

	@Test
	void protectedEndpointReturns401JsonWithoutToken() throws Exception {
		HttpResponse<String> response = get("/api/projects");
		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("application/json"));
		assertThat(response.body()).contains("\"status\":401", "\"path\":\"/api/projects\"");
	}

	private HttpResponse<String> get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
		return http.send(request, HttpResponse.BodyHandlers.ofString());
	}

}
