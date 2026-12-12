package com.taskmanager.api.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Small HTTP client for integration tests against the app on a random port. */
public class ApiClient {

	private final HttpClient http = HttpClient.newHttpClient();

	private final JsonMapper json = JsonMapper.builder().build();

	private final int port;

	public ApiClient(int port) {
		this.port = port;
	}

	/** A registered and logged-in user. */
	public record Session(UUID id, String email, String token) {
	}

	public record Response(int status, String body, JsonNode json, HttpResponse<String> raw) {
	}

	public Response send(String method, String path, String body, String token) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(body))
				.header("Content-Type", "application/json");
		if (token != null) {
			request.header("Authorization", "Bearer " + token);
		}
		HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
		JsonNode parsed = response.body().isEmpty() ? null : json.readTree(response.body());
		return new Response(response.statusCode(), response.body(), parsed, response);
	}

	public Response get(String path, Session as) throws Exception {
		return send("GET", path, null, as.token());
	}

	public Response post(String path, String body, Session as) throws Exception {
		return send("POST", path, body, as.token());
	}

	public Response patch(String path, String body, Session as) throws Exception {
		return send("PATCH", path, body, as.token());
	}

	/**
	 * PATCH with the item's current {@code version} added to the body, as a client that has just loaded
	 * the item sends it (the version is required, D-44). The version is read as {@code as}; when that user
	 * can't see the item, 0 is sent, since the 404 and 403 checks come before the version check.
	 */
	public Response patchCurrent(String path, String body, Session as) throws Exception {
		Response current = get(path.replaceFirst("/status$", ""), as);
		long version = current.status() == 200 ? current.json().get("version").asLong() : 0;
		String rest = body.substring(1).strip();
		return patch(path, "{\"version\":" + version + (rest.equals("}") ? "}" : "," + rest), as);
	}

	public Response delete(String path, Session as) throws Exception {
		return send("DELETE", path, null, as.token());
	}

	/** Registers a user with a unique email and logs in. */
	public Session newUser(String name) throws Exception {
		String email = name.toLowerCase().replace(' ', '.') + "-" + UUID.randomUUID() + "@example.com";
		Response registered = send("POST", "/api/auth/register",
				"{\"name\":\"%s\",\"email\":\"%s\",\"password\":\"correct-horse-1\"}".formatted(name, email), null);
		assertThat(registered.status()).as(registered.body()).isEqualTo(201);
		Response login = send("POST", "/api/auth/login",
				"{\"email\":\"%s\",\"password\":\"correct-horse-1\"}".formatted(email), null);
		assertThat(login.status()).as(login.body()).isEqualTo(200);
		return new Session(UUID.fromString(registered.json().get("id").asString()), email,
				login.json().get("accessToken").asString());
	}

}
