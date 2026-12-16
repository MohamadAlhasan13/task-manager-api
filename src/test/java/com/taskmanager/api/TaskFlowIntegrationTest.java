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

/**
 * Tasks over real HTTP on PostgreSQL with the spec's people (section 12): the owner, Bob (a member)
 * and an outsider. Covers who may do what, partial updates, and search / filter / sort / paging.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class TaskFlowIntegrationTest {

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
		Response created = api.post("/api/projects", "{\"name\":\"Website\"}", owner);
		projectId = created.json().get("id").asString();
		assertThat(api.post("/api/projects/" + projectId + "/members", "{\"email\":\"%s\"}".formatted(bob.email()),
				owner).status()).isEqualTo(201);
	}

	private String tasks() {
		return "/api/projects/" + projectId + "/tasks";
	}

	private String createTask(String json) throws Exception {
		Response created = api.post(tasks(), json, owner);
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		return created.json().get("id").asString();
	}

	private static List<String> titles(Response page) {
		List<String> titles = new ArrayList<>();
		page.json().get("content").forEach(task -> titles.add(task.get("title").asString()));
		return titles;
	}

	@Test
	void ownerCreatesATaskWithDefaults() throws Exception {
		Response created = api.post(tasks(), "{\"title\":\"  Write docs \"}", owner);

		assertThat(created.status()).isEqualTo(201);
		JsonNode task = created.json();
		assertThat(created.raw().headers().firstValue("Location")).hasValue("/api/tasks/" + task.get("id").asString());
		assertThat(task.get("title").asString()).isEqualTo("Write docs");
		assertThat(task.get("status").asString()).isEqualTo("TODO");
		assertThat(task.get("priority").asString()).isEqualTo("MEDIUM");
		assertThat(task.get("assignee").isNull()).isTrue();
		assertThat(task.get("overdue").asBoolean()).isFalse();
		assertThat(task.get("projectId").asString()).isEqualTo(projectId);
	}

	@Test
	void theAssigneeMustBeAMember() throws Exception {
		Response rejected = api.post(tasks(), "{\"title\":\"x\",\"assigneeId\":\"%s\"}".formatted(outsider.id()), owner);

		assertThat(rejected.status()).isEqualTo(400);
		assertThat(rejected.json().get("message").asString()).isEqualTo("Assignee must be a member of this project");

		Response assigned = api.post(tasks(), "{\"title\":\"x\",\"assigneeId\":\"%s\"}".formatted(bob.id()), owner);
		assertThat(assigned.status()).isEqualTo(201);
		assertThat(assigned.json().get("assignee").get("name").asString()).isEqualTo("Bob Member");
	}

	@Test
	void bobMovesHisOwnTaskButCantEditItOrTouchOthers() throws Exception {
		String bobsTask = createTask("{\"title\":\"Bob's task\",\"assigneeId\":\"%s\"}".formatted(bob.id()));
		String unassigned = createTask("{\"title\":\"Nobody's task\"}");

		Response moved = api.patchCurrent("/api/tasks/" + bobsTask + "/status", "{\"status\":\"IN_PROGRESS\"}", bob);
		assertThat(moved.status()).isEqualTo(200);
		assertThat(moved.json().get("status").asString()).isEqualTo("IN_PROGRESS");

		assertThat(api.patchCurrent("/api/tasks/" + bobsTask, "{\"title\":\"Renamed\"}", bob).status()).isEqualTo(403);
		assertThat(api.patchCurrent("/api/tasks/" + unassigned + "/status", "{\"status\":\"DONE\"}", bob).status())
				.isEqualTo(403);
		assertThat(api.post(tasks(), "{\"title\":\"x\"}", bob).status()).isEqualTo(403);
		assertThat(api.delete("/api/tasks/" + bobsTask, bob).status()).isEqualTo(403);

		assertThat(api.get("/api/tasks/" + bobsTask, bob).status()).isEqualTo(200);
		assertThat(api.get(tasks(), bob).status()).isEqualTo(200);
	}

	@Test
	void anOutsiderGets404Everywhere() throws Exception {
		String task = createTask("{\"title\":\"Secret\"}");

		Response get = api.get("/api/tasks/" + task, outsider);
		assertThat(get.status()).isEqualTo(404);
		assertThat(get.json().get("message").asString()).isEqualTo("Task not found");
		assertThat(api.get(tasks(), outsider).status()).isEqualTo(404);
		assertThat(api.patchCurrent("/api/tasks/" + task + "/status", "{\"status\":\"DONE\"}", outsider).status())
				.isEqualTo(404);
		assertThat(api.delete("/api/tasks/" + task, outsider).status()).isEqualTo(404);
		assertThat(api.get("/api/tasks/" + UUID.randomUUID(), owner).status()).isEqualTo(404);
	}

	@Test
	void patchChangesOnlyTheFieldsSentAndNullClears() throws Exception {
		String task = createTask("{\"title\":\"Ship\",\"description\":\"Soon\",\"priority\":\"HIGH\",\"dueDate\":\"%s\",\"assigneeId\":\"%s\"}"
				.formatted(TODAY.plusDays(3), bob.id()));

		Response updated = api.patchCurrent("/api/tasks/" + task, "{\"assigneeId\":null,\"dueDate\":null}", owner);

		assertThat(updated.status()).isEqualTo(200);
		JsonNode body = updated.json();
		assertThat(body.get("title").asString()).isEqualTo("Ship");
		assertThat(body.get("description").asString()).isEqualTo("Soon");
		assertThat(body.get("priority").asString()).isEqualTo("HIGH");
		assertThat(body.get("assignee").isNull()).isTrue();
		assertThat(body.get("dueDate").isNull()).isTrue();
		assertThat(jdbc.queryForObject("SELECT assignee_id IS NULL AND due_date IS NULL FROM tasks WHERE id = ?",
				Boolean.class, UUID.fromString(task))).isTrue();

		assertThat(api.patchCurrent("/api/tasks/" + task, "{\"title\":null}", owner).status()).isEqualTo(400);
	}

	@Test
	void overdueIsBeforeTodayAndNotDone() throws Exception {
		String late = createTask("{\"title\":\"Late\",\"dueDate\":\"%s\"}".formatted(TODAY.minusDays(1)));
		String dueToday = createTask("{\"title\":\"Today\",\"dueDate\":\"%s\"}".formatted(TODAY));

		assertThat(api.get("/api/tasks/" + late, owner).json().get("overdue").asBoolean()).isTrue();
		assertThat(api.get("/api/tasks/" + dueToday, owner).json().get("overdue").asBoolean()).isFalse();

		Response done = api.patchCurrent("/api/tasks/" + late + "/status", "{\"status\":\"DONE\"}", owner);
		assertThat(done.json().get("overdue").asBoolean()).isFalse();
	}

	@Test
	void searchFiltersCombineAndMatchLiterally() throws Exception {
		createTask("{\"title\":\"Fix LOGIN page\",\"priority\":\"HIGH\",\"assigneeId\":\"%s\"}".formatted(bob.id()));
		createTask("{\"title\":\"login API\",\"priority\":\"LOW\"}");
		createTask("{\"title\":\"Signup\",\"priority\":\"HIGH\"}");
		createTask("{\"title\":\"100% done_check\"}");

		assertThat(titles(api.get(tasks() + "?q=login&sort=createdAt,asc", owner)))
				.containsExactly("Fix LOGIN page", "login API");
		assertThat(titles(api.get(tasks() + "?q=login&priority=HIGH", owner))).containsExactly("Fix LOGIN page");
		assertThat(titles(api.get(tasks() + "?assigneeId=" + bob.id(), owner))).containsExactly("Fix LOGIN page");
		assertThat(titles(api.get(tasks() + "?assigneeId=none&priority=HIGH", owner))).containsExactly("Signup");
		assertThat(titles(api.get(tasks() + "?q=%25", owner))).containsExactly("100% done_check");
		assertThat(titles(api.get(tasks() + "?q=e_c", owner))).containsExactly("100% done_check");
		assertThat(titles(api.get(tasks() + "?status=DONE", owner))).isEmpty();
	}

	@Test
	void sortByDueDatePutsTasksWithoutADueDateLast() throws Exception {
		createTask("{\"title\":\"No date\"}");
		createTask("{\"title\":\"Later\",\"dueDate\":\"%s\"}".formatted(TODAY.plusDays(5)));
		createTask("{\"title\":\"Sooner\",\"dueDate\":\"%s\"}".formatted(TODAY.plusDays(1)));

		assertThat(titles(api.get(tasks() + "?sort=dueDate,asc", owner))).containsExactly("Sooner", "Later", "No date");
		assertThat(titles(api.get(tasks() + "?sort=dueDate,desc", owner))).containsExactly("Later", "Sooner", "No date");
		assertThat(titles(api.get(tasks(), owner))).containsExactly("Sooner", "Later", "No date");
	}

	@Test
	void pagesDontOverlapAndReportTotals() throws Exception {
		for (int i = 1; i <= 5; i++) {
			createTask("{\"title\":\"Task %d\"}".formatted(i));
		}

		Response first = api.get(tasks() + "?size=2&sort=createdAt,asc", owner);
		Response last = api.get(tasks() + "?size=2&page=2&sort=createdAt,asc", owner);

		assertThat(first.json().get("totalElements").asLong()).isEqualTo(5);
		assertThat(first.json().get("totalPages").asInt()).isEqualTo(3);
		List<String> all = new ArrayList<>(titles(first));
		all.addAll(titles(api.get(tasks() + "?size=2&page=1&sort=createdAt,asc", owner)));
		all.addAll(titles(last));
		assertThat(all).containsExactly("Task 1", "Task 2", "Task 3", "Task 4", "Task 5");
		assertThat(api.get(tasks() + "?size=101", owner).status()).isEqualTo(400);
	}

	@Test
	void deletingATaskDeletesItsComments() throws Exception {
		String task = createTask("{\"title\":\"Old\"}");
		jdbc.update("INSERT INTO comments (task_id, author_id, body) VALUES (?, ?, 'Hi')", UUID.fromString(task),
				owner.id());

		assertThat(api.delete("/api/tasks/" + task, owner).status()).isEqualTo(204);

		assertThat(api.get("/api/tasks/" + task, owner).status()).isEqualTo(404);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM comments WHERE task_id = ?", Long.class,
				UUID.fromString(task))).isZero();
	}

	@Test
	void anArchivedProjectsTasksAreReadOnly() throws Exception {
		String task = createTask("{\"title\":\"Frozen\",\"assigneeId\":\"%s\"}".formatted(bob.id()));
		assertThat(api.post("/api/projects/" + projectId + "/archive", null, owner).status()).isEqualTo(200);

		assertThat(api.post(tasks(), "{\"title\":\"x\"}", owner).status()).isEqualTo(409);
		assertThat(api.patchCurrent("/api/tasks/" + task, "{\"title\":\"y\"}", owner).status()).isEqualTo(409);
		assertThat(api.patchCurrent("/api/tasks/" + task + "/status", "{\"status\":\"DONE\"}", bob).status()).isEqualTo(409);
		assertThat(api.delete("/api/tasks/" + task, owner).status()).isEqualTo(409);
		assertThat(api.get("/api/tasks/" + task, bob).status()).isEqualTo(200);
		assertThat(titles(api.get(tasks(), bob))).containsExactly("Frozen");
	}

}
