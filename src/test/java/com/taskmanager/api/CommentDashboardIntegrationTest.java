package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.taskmanager.api.support.ApiClient;
import com.taskmanager.api.support.ApiClient.Response;
import com.taskmanager.api.support.ApiClient.Session;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/** Comments and the dashboard over real HTTP on PostgreSQL, with an owner, a member and an outsider. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class CommentDashboardIntegrationTest {

	private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	private ApiClient api;

	private Session owner;

	private Session bob;

	private Session outsider;

	private String projectId;

	@BeforeEach
	void setUp() throws Exception {
		api = new ApiClient(port);
		owner = api.newUser("Olivia Owner");
		bob = api.newUser("Bob Member");
		outsider = api.newUser("Nora Outsider");
		projectId = api.post("/api/projects", "{\"name\":\"Website\"}", owner).json().get("id").asString();
		assertThat(api.post("/api/projects/" + projectId + "/members", "{\"email\":\"%s\"}".formatted(bob.email()),
				owner).status()).isEqualTo(201);
	}

	private String createTask(String json) throws Exception {
		Response created = api.post("/api/projects/" + projectId + "/tasks", json, owner);
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		return created.json().get("id").asString();
	}

	private String comments(String taskId) {
		return "/api/tasks/" + taskId + "/comments";
	}

	private static List<String> values(JsonNode array, String field) {
		List<String> values = new ArrayList<>();
		array.forEach(node -> values.add(node.get(field).asString()));
		return values;
	}

	@Test
	void ownerAndMemberCommentAndSeeThemOldestFirst() throws Exception {
		String task = createTask("{\"title\":\"Review\"}");

		Response first = api.post(comments(task), "{\"body\":\"  Please review \"}", owner);
		Response second = api.post(comments(task), "{\"body\":\"Done, looks good\"}", bob);

		assertThat(first.status()).isEqualTo(201);
		assertThat(first.json().get("body").asString()).isEqualTo("Please review");
		assertThat(second.json().get("author").get("id").asString()).isEqualTo(bob.id().toString());

		JsonNode list = api.get(comments(task), bob).json();
		assertThat(values(list, "body")).containsExactly("Please review", "Done, looks good");
		assertThat(list.get(0).get("author").get("name").asString()).isEqualTo("Olivia Owner");
		assertThat(list.get(0).get("createdAt").asString()).isNotBlank();
	}

	@Test
	void outsidersGet404AndBlankCommentsAre400() throws Exception {
		String task = createTask("{\"title\":\"Review\"}");

		assertThat(api.get(comments(task), outsider).status()).isEqualTo(404);
		Response posted = api.post(comments(task), "{\"body\":\"Hi\"}", outsider);
		assertThat(posted.status()).isEqualTo(404);
		assertThat(posted.json().get("message").asString()).isEqualTo("Task not found");
		assertThat(api.post(comments(task), "{\"body\":\" \"}", bob).status()).isEqualTo(400);
		assertThat(api.get(comments(UUID.randomUUID().toString()), owner).status()).isEqualTo(404);
		// Only this test's task: other tests in this class leave their comments in the shared database.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM comments WHERE task_id = ?", Long.class, UUID.fromString(task)))
				.isZero();
	}

	@Test
	void commentsOfAnArchivedProjectAreReadOnly() throws Exception {
		String task = createTask("{\"title\":\"Review\"}");
		api.post(comments(task), "{\"body\":\"Before\"}", bob);
		api.post("/api/projects/" + projectId + "/archive", null, owner);

		assertThat(api.post(comments(task), "{\"body\":\"After\"}", bob).status()).isEqualTo(409);
		assertThat(values(api.get(comments(task), bob).json(), "body")).containsExactly("Before");
	}

	@Test
	void authorsEditAndDeleteOnlyTheirOwnComments() throws Exception {
		String task = createTask("{\"title\":\"Review\"}");
		JsonNode bobs = api.post(comments(task), "{\"body\":\"Frist\"}", bob).json();
		String bobsComment = comments(task) + "/" + bobs.get("id").asString();
		assertThat(bobs.get("version").asLong()).isZero();
		assertThat(bobs.get("editedAt").isNull()).isTrue();

		Response edited = api.patch(bobsComment, "{\"body\":\" First \",\"version\":0}", bob);
		assertThat(edited.status()).as(edited.body()).isEqualTo(200);
		assertThat(edited.json().get("body").asString()).isEqualTo("First");
		assertThat(edited.json().get("version").asLong()).isEqualTo(1);
		assertThat(edited.json().get("editedAt").asString()).isNotBlank();

		// The same edit again from an old screen: 409, the text stays.
		Response stale = api.patch(bobsComment, "{\"body\":\"Overwritten\",\"version\":0}", bob);
		assertThat(stale.status()).isEqualTo(409);
		assertThat(api.patch(bobsComment, "{\"body\":\"No version\"}", bob).status()).isEqualTo(400);

		// Not the author: the owner gets 403, an outsider 404, and a comment id on another task 404.
		Response byOwner = api.patch(bobsComment, "{\"body\":\"Owner edit\",\"version\":1}", owner);
		assertThat(byOwner.status()).isEqualTo(403);
		assertThat(byOwner.json().get("message").asString()).isEqualTo("Only the author can change this comment");
		assertThat(api.delete(bobsComment, owner).status()).isEqualTo(403);
		assertThat(api.delete(bobsComment, outsider).status()).isEqualTo(404);
		String otherTask = createTask("{\"title\":\"Other\"}");
		Response wrongTask = api.delete(comments(otherTask) + "/" + bobs.get("id").asString(), bob);
		assertThat(wrongTask.status()).isEqualTo(404);
		assertThat(wrongTask.json().get("message").asString()).isEqualTo("Comment not found");
		assertThat(values(api.get(comments(task), owner).json(), "body")).containsExactly("First");

		assertThat(api.delete(bobsComment, bob).status()).isEqualTo(204);
		assertThat(api.get(comments(task), owner).json()).isEmpty();
		assertThat(api.delete(bobsComment, bob).status()).isEqualTo(404);
	}

	@Test
	void commentsOfAnArchivedProjectCantBeEditedOrDeleted() throws Exception {
		String task = createTask("{\"title\":\"Review\"}");
		String id = api.post(comments(task), "{\"body\":\"Before\"}", bob).json().get("id").asString();
		api.post("/api/projects/" + projectId + "/archive", null, owner);

		assertThat(api.patch(comments(task) + "/" + id, "{\"body\":\"After\",\"version\":0}", bob).status())
				.isEqualTo(409);
		assertThat(api.delete(comments(task) + "/" + id, bob).status()).isEqualTo(409);
		assertThat(values(api.get(comments(task), bob).json(), "body")).containsExactly("Before");
	}

	@Test
	void dashboardCountsStatusesAndListsOverdueAndMyTasks() throws Exception {
		String late = createTask("{\"title\":\"Late\",\"dueDate\":\"%s\",\"assigneeId\":\"%s\"}"
				.formatted(TODAY.minusDays(1), bob.id()));
		String veryLate = createTask("{\"title\":\"Very late\",\"dueDate\":\"%s\"}".formatted(TODAY.minusDays(9)));
		createTask("{\"title\":\"Due today\",\"dueDate\":\"%s\",\"assigneeId\":\"%s\"}".formatted(TODAY, bob.id()));
		createTask("{\"title\":\"No date\",\"assigneeId\":\"%s\"}".formatted(bob.id()));
		String doneLate = createTask("{\"title\":\"Done late\",\"dueDate\":\"%s\",\"assigneeId\":\"%s\"}"
				.formatted(TODAY.minusDays(3), bob.id()));
		api.patchCurrent("/api/tasks/" + doneLate + "/status", "{\"status\":\"DONE\"}", bob);
		api.patchCurrent("/api/tasks/" + late + "/status", "{\"status\":\"IN_PROGRESS\"}", bob);

		Response response = api.get("/api/projects/" + projectId + "/dashboard", bob);

		assertThat(response.status()).isEqualTo(200);
		JsonNode d = response.json();
		assertThat(d.get("statusCounts").get("TODO").asLong()).isEqualTo(3);
		assertThat(d.get("statusCounts").get("IN_PROGRESS").asLong()).isEqualTo(1);
		assertThat(d.get("statusCounts").get("DONE").asLong()).isEqualTo(1);
		assertThat(d.get("overdueCount").asLong()).isEqualTo(2);
		assertThat(values(d.get("overdueTasks"), "title")).containsExactly("Very late", "Late");
		assertThat(d.get("overdueTasks").get(0).get("overdue").asBoolean()).isTrue();
		assertThat(d.get("myTaskCount").asLong()).isEqualTo(3);
		assertThat(values(d.get("myTasks"), "title")).containsExactly("Late", "Due today", "No date");
		assertThat(veryLate).isNotBlank();

		JsonNode ownerView = api.get("/api/projects/" + projectId + "/dashboard", owner).json();
		assertThat(ownerView.get("myTaskCount").asLong()).isZero();
		assertThat(ownerView.get("overdueCount").asLong()).isEqualTo(2);
	}

	@Test
	void anEmptyProjectHasZeroCountsAndOutsidersGet404() throws Exception {
		JsonNode d = api.get("/api/projects/" + projectId + "/dashboard", owner).json();

		assertThat(d.get("statusCounts").properties()).hasSize(3);
		assertThat(d.get("statusCounts").get("TODO").asLong()).isZero();
		assertThat(d.get("statusCounts").get("DONE").asLong()).isZero();
		assertThat(d.get("overdueTasks").isEmpty()).isTrue();
		assertThat(api.get("/api/projects/" + projectId + "/dashboard", outsider).status()).isEqualTo(404);
	}

	@Test
	void dashboardListsAreCappedAt50WithFullTotals() throws Exception {
		jdbc.update("""
				INSERT INTO tasks (project_id, title, due_date, assignee_id)
				SELECT ?, 'Old ' || n, ?::date - n, ? FROM generate_series(1, 60) AS n
				""", UUID.fromString(projectId), TODAY.toString(), bob.id());

		JsonNode d = api.get("/api/projects/" + projectId + "/dashboard", bob).json();

		assertThat(d.get("overdueCount").asLong()).isEqualTo(60);
		assertThat(d.get("overdueTasks").size()).isEqualTo(50);
		assertThat(d.get("overdueTasks").get(0).get("title").asString()).isEqualTo("Old 60");
		assertThat(d.get("myTaskCount").asLong()).isEqualTo(60);
		assertThat(d.get("myTasks").size()).isEqualTo(50);
		assertThat(d.get("statusCounts").get("TODO").asLong()).isEqualTo(60);
	}

}
