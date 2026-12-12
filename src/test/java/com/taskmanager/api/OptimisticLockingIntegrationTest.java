package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.support.ApiClient;
import com.taskmanager.api.support.ApiClient.Response;
import com.taskmanager.api.support.ApiClient.Session;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Optimistic locking (D-43) over real HTTP on PostgreSQL: the "stale screen" case, where a client
 * sends the version it last saw, and the "overlapping requests" case, where Hibernate's
 * {@code @Version} check stops one transaction from overwriting another one's change.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class OptimisticLockingIntegrationTest {

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TaskRepository tasks;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private ApiClient api;

	private Session owner;

	private Session bob;

	private String projectId;

	private String taskId;

	@BeforeEach
	void setUp() throws Exception {
		api = new ApiClient(port);
		owner = api.newUser("Olivia Owner");
		bob = api.newUser("Bob Member");
		projectId = api.post("/api/projects", "{\"name\":\"Website\"}", owner).json().get("id").asString();
		assertThat(api.post("/api/projects/" + projectId + "/members", "{\"email\":\"%s\"}".formatted(bob.email()),
				owner).status()).isEqualTo(201);
		Response created = api.post("/api/projects/" + projectId + "/tasks",
				"{\"title\":\"Login page\",\"assigneeId\":\"%s\"}".formatted(bob.id()), owner);
		assertThat(created.json().get("version").asLong()).isZero();
		taskId = created.json().get("id").asString();
	}

	private Map<String, Object> row() {
		return jdbc.queryForMap("select title, status, assignee_id, version from tasks where id = ?::uuid", taskId);
	}

	@Test
	void aStaleScreenGets409AndTheNewerChangeIsKept() throws Exception {
		// Both people loaded the task at version 0. Bob saves first.
		Response bobSaves = api.patch("/api/tasks/" + taskId + "/status", "{\"status\":\"IN_PROGRESS\",\"version\":0}", bob);
		assertThat(bobSaves.status()).isEqualTo(200);
		assertThat(bobSaves.json().get("version").asLong()).isEqualTo(1);

		// The owner's screen still says version 0: refused, nothing overwritten.
		Response ownerSaves = api.patch("/api/tasks/" + taskId, "{\"title\":\"Sign-in page\",\"version\":0}", owner);
		assertThat(ownerSaves.status()).isEqualTo(409);
		assertThat(ownerSaves.json().get("message").asString())
				.isEqualTo("This task was changed by someone else. Reload it and try again.");
		assertThat(row()).containsEntry("title", "Login page").containsEntry("status", "IN_PROGRESS")
				.containsEntry("version", 1L);

		// After reloading (version 1) the owner's change goes through.
		Response retry = api.patch("/api/tasks/" + taskId, "{\"title\":\"Sign-in page\",\"version\":1}", owner);
		assertThat(retry.status()).isEqualTo(200);
		assertThat(retry.json().get("version").asLong()).isEqualTo(2);
		assertThat(row()).containsEntry("title", "Sign-in page").containsEntry("status", "IN_PROGRESS");
	}

	@Test
	void everyChangeWithoutAVersionIsRejectedAndChangesNothing() throws Exception {
		// D-44: no "last write wins" path is left, so a client can't overwrite someone's change by
		// leaving the version out.
		for (Response missing : new Response[] {
				api.patch("/api/tasks/" + taskId, "{\"priority\":\"HIGH\"}", owner),
				api.patch("/api/tasks/" + taskId + "/status", "{\"status\":\"DONE\"}", bob),
				api.patch("/api/projects/" + projectId, "{\"name\":\"Renamed\"}", owner) }) {
			assertThat(missing.status()).as(missing.body()).isEqualTo(400);
			assertThat(missing.json().get("fieldErrors").get("version").asString()).isEqualTo("must not be null");
		}
		assertThat(row()).containsEntry("status", "TODO").containsEntry("version", 0L);
		assertThat(api.get("/api/tasks/" + taskId, owner).json().get("priority").asString()).isEqualTo("MEDIUM");
		assertThat(api.get("/api/projects/" + projectId, owner).json().get("name").asString()).isEqualTo("Website");
	}

	@Test
	void removingAMemberUnassignsTheirTasksAndIncreasesTheVersion() throws Exception {
		assertThat(api.delete("/api/projects/" + projectId + "/members/" + bob.id(), owner).status()).isEqualTo(204);
		assertThat(row()).containsEntry("assignee_id", null).containsEntry("version", 1L);

		// A screen loaded before the removal can't put the old state back.
		assertThat(api.patch("/api/tasks/" + taskId, "{\"title\":\"x\",\"version\":0}", owner).status()).isEqualTo(409);
	}

	@Test
	void aStaleProjectEditGets409() throws Exception {
		Response first = api.patch("/api/projects/" + projectId, "{\"name\":\"Website v2\",\"version\":0}", owner);
		assertThat(first.status()).isEqualTo(200);
		assertThat(first.json().get("version").asLong()).isEqualTo(1);

		Response stale = api.patch("/api/projects/" + projectId, "{\"description\":\"Old view\",\"version\":0}", owner);
		assertThat(stale.status()).isEqualTo(409);
		assertThat(stale.json().get("message").asString())
				.isEqualTo("This project was changed by someone else. Reload it and try again.");
		assertThat(jdbc.queryForObject("select description from projects where id = ?::uuid", String.class, projectId))
				.isNull();
	}

	@Test
	void overlappingTransactionsCantOverwriteEachOther() {
		UUID id = UUID.fromString(taskId);
		TransactionTemplate outer = new TransactionTemplate(transactionManager);
		TransactionTemplate inner = new TransactionTemplate(transactionManager);
		inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		// The owner's request reads the task; meanwhile Bob's request changes the status and commits;
		// then the owner's request changes the title and tries to commit with the old version.
		assertThatThrownBy(() -> outer.executeWithoutResult(ownerTx -> {
			Task ownersCopy = tasks.findById(id).orElseThrow();
			inner.executeWithoutResult(bobTx -> tasks.findById(id).orElseThrow().setStatus(TaskStatus.IN_PROGRESS));
			ownersCopy.setTitle("Sign-in page");
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);

		// Without @Version the owner's commit would have written status TODO back.
		assertThat(row()).containsEntry("title", "Login page").containsEntry("status", "IN_PROGRESS")
				.containsEntry("version", 1L);
	}

}
