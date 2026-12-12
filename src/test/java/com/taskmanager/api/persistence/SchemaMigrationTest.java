package com.taskmanager.api.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.taskmanager.api.TestcontainersConfiguration;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Checks that the Flyway migrations (V1-V5) build the schema from the ERD and that the
 * database itself enforces every constraint, using plain SQL so no Java-side validation helps.
 *
 * <p>Not transactional: each statement commits on its own, so a rejected statement doesn't
 * abort the rest of the test. Tables are emptied after each test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SchemaMigrationTest {

	@Autowired
	private JdbcTemplate jdbc;

	@AfterEach
	void emptyTables() {
		jdbc.execute("DELETE FROM comments; DELETE FROM tasks; DELETE FROM project_members; "
				+ "DELETE FROM projects; DELETE FROM users");
	}

	// ---- helpers: each returns the generated id ----

	private UUID user(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (name, email, password_hash) VALUES ('User', ?, 'hash') RETURNING id",
				UUID.class, email);
	}

	private UUID project(UUID ownerId) {
		return jdbc.queryForObject("INSERT INTO projects (owner_id, name) VALUES (?, 'Project') RETURNING id",
				UUID.class, ownerId);
	}

	private void member(UUID projectId, UUID userId) {
		jdbc.update("INSERT INTO project_members (project_id, user_id) VALUES (?, ?)", projectId, userId);
	}

	private UUID task(UUID projectId) {
		return jdbc.queryForObject("INSERT INTO tasks (project_id, title) VALUES (?, 'Task') RETURNING id",
				UUID.class, projectId);
	}

	private UUID comment(UUID taskId, UUID authorId) {
		return jdbc.queryForObject(
				"INSERT INTO comments (task_id, author_id, body) VALUES (?, ?, 'Hi') RETURNING id",
				UUID.class, taskId, authorId);
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	private static void assertRejectedBy(String constraint, Runnable statement) {
		assertThatThrownBy(statement::run)
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining(constraint);
	}

	// ---- migrations ----

	@Test
	void allSixMigrationsAreApplied() {
		List<String> versions = jdbc.queryForList(
				"SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);

		assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7");
	}

	@Test
	void projectsAndTasksStartAtVersionZeroAndRejectNegativeVersions() {
		UUID projectId = project(user("owner@example.com"));
		UUID taskId = task(projectId);

		assertThat(jdbc.queryForObject("SELECT version FROM projects WHERE id = ?", Long.class, projectId)).isZero();
		assertThat(jdbc.queryForObject("SELECT version FROM tasks WHERE id = ?", Long.class, taskId)).isZero();
		assertRejectedBy("ck_projects_version_not_negative",
				() -> jdbc.update("UPDATE projects SET version = -1 WHERE id = ?", projectId));
		assertRejectedBy("ck_tasks_version_not_negative",
				() -> jdbc.update("UPDATE tasks SET version = -1 WHERE id = ?", taskId));
	}

	@Test
	void commentsStartAtVersionZeroUneditedAndRejectNegativeVersions() {
		UUID ownerId = user("owner@example.com");
		UUID commentId = comment(task(project(ownerId)), ownerId);

		assertThat(jdbc.queryForObject("SELECT version FROM comments WHERE id = ?", Long.class, commentId)).isZero();
		assertThat(jdbc.queryForObject("SELECT edited_at FROM comments WHERE id = ?", java.time.OffsetDateTime.class,
				commentId)).isNull();
		assertRejectedBy("ck_comments_version_not_negative",
				() -> jdbc.update("UPDATE comments SET version = -1 WHERE id = ?", commentId));
	}

	// ---- users ----

	@Test
	void emailIsUnique() {
		user("alice@example.com");

		assertRejectedBy("uq_users_email", () -> user("alice@example.com"));
	}

	@Test
	void emailMustBeStoredNormalized() {
		assertRejectedBy("ck_users_email_normalized", () -> user("Alice@Example.com"));
		assertRejectedBy("ck_users_email_normalized", () -> user(" alice@example.com"));
		assertRejectedBy("ck_users_email_normalized", () -> user("alice@example.com\n"));
		assertRejectedBy("ck_users_email_not_blank", () -> user(""));
	}

	@Test
	void requiredColumnsAreNotNull() {
		assertRejectedBy("password_hash", () -> jdbc.update(
				"INSERT INTO users (name, email) VALUES ('User', 'nohash@example.com')"));
		assertRejectedBy("owner_id", () -> jdbc.update("INSERT INTO projects (name) VALUES ('Project')"));
		UUID projectId = project(user("owner@example.com"));
		assertRejectedBy("title", () -> jdbc.update("INSERT INTO tasks (project_id) VALUES (?)", projectId));
	}

	@Test
	void namesTitlesAndBodiesMustNotBeBlank() {
		assertRejectedBy("ck_users_name_not_blank", () -> jdbc.update(
				"INSERT INTO users (name, email, password_hash) VALUES ('  ', 'blank@example.com', 'hash')"));
		assertRejectedBy("ck_users_name_not_blank", () -> jdbc.update(
				"INSERT INTO users (name, email, password_hash) VALUES (E'\\n\\t', 'blank@example.com', 'hash')"));

		UUID ownerId = user("owner@example.com");
		assertRejectedBy("ck_projects_name_not_blank", () -> jdbc.update(
				"INSERT INTO projects (owner_id, name) VALUES (?, ' ')", ownerId));

		UUID projectId = project(ownerId);
		assertRejectedBy("ck_tasks_title_not_blank", () -> jdbc.update(
				"INSERT INTO tasks (project_id, title) VALUES (?, '')", projectId));

		UUID taskId = task(projectId);
		assertRejectedBy("ck_comments_body_not_blank", () -> jdbc.update(
				"INSERT INTO comments (task_id, author_id, body) VALUES (?, ?, E'\\t ')", taskId, ownerId));
	}

	@Test
	void textLengthsAreLimited() {
		UUID projectId = project(user("owner@example.com"));

		assertThatThrownBy(() -> jdbc.update("INSERT INTO tasks (project_id, title) VALUES (?, ?)",
				projectId, "x".repeat(201)))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("too long");
	}

	// ---- projects and members ----

	@Test
	void projectDefaultsAreApplied() {
		UUID projectId = project(user("owner@example.com"));

		var row = jdbc.queryForMap("SELECT archived, created_at, updated_at FROM projects WHERE id = ?", projectId);

		assertThat(row.get("archived")).isEqualTo(false);
		assertThat(row.get("created_at")).isNotNull();
		assertThat(row.get("updated_at")).isNotNull();
	}

	@Test
	void aUserIsAMemberOfAProjectAtMostOnce() {
		UUID ownerId = user("owner@example.com");
		UUID projectId = project(ownerId);
		member(projectId, ownerId);

		assertRejectedBy("pk_project_members", () -> member(projectId, ownerId));
	}

	@Test
	void foreignKeysRejectUnknownRows() {
		UUID unknown = UUID.randomUUID();
		UUID projectId = project(user("owner@example.com"));

		assertRejectedBy("fk_projects_owner", () -> project(unknown));
		assertRejectedBy("fk_project_members_user", () -> member(projectId, unknown));
		assertRejectedBy("fk_tasks_project", () -> task(unknown));
		assertRejectedBy("fk_tasks_assignee", () -> jdbc.update(
				"INSERT INTO tasks (project_id, title, assignee_id) VALUES (?, 'Task', ?)", projectId, unknown));
	}

	// ---- tasks ----

	@Test
	void newTasksDefaultToTodoAndMedium() {
		UUID taskId = task(project(user("owner@example.com")));

		var row = jdbc.queryForMap(
				"SELECT status, priority, assignee_id, due_date, created_at, updated_at FROM tasks WHERE id = ?",
				taskId);

		assertThat(row.get("status")).isEqualTo("TODO");
		assertThat(row.get("priority")).isEqualTo("MEDIUM");
		assertThat(row.get("assignee_id")).isNull();
		assertThat(row.get("due_date")).isNull();
		assertThat(row.get("created_at")).isNotNull();
		assertThat(row.get("updated_at")).isNotNull();
	}

	@Test
	void statusAndPriorityOnlyAcceptKnownValues() {
		UUID projectId = project(user("owner@example.com"));

		assertRejectedBy("ck_tasks_status", () -> jdbc.update(
				"INSERT INTO tasks (project_id, title, status) VALUES (?, 'Task', 'BLOCKED')", projectId));
		assertRejectedBy("ck_tasks_status", () -> jdbc.update(
				"INSERT INTO tasks (project_id, title, status) VALUES (?, 'Task', 'todo')", projectId));
		assertRejectedBy("ck_tasks_priority", () -> jdbc.update(
				"INSERT INTO tasks (project_id, title, priority) VALUES (?, 'Task', 'URGENT')", projectId));

		for (String status : List.of("TODO", "IN_PROGRESS", "DONE")) {
			jdbc.update("INSERT INTO tasks (project_id, title, status) VALUES (?, 'Task', ?)", projectId, status);
		}
		for (String priority : List.of("LOW", "MEDIUM", "HIGH")) {
			jdbc.update("INSERT INTO tasks (project_id, title, priority) VALUES (?, 'Task', ?)", projectId, priority);
		}
		assertThat(count("tasks")).isEqualTo(6);
	}

	@Test
	void dueDateIsDateOnly() {
		UUID projectId = project(user("owner@example.com"));
		UUID taskId = jdbc.queryForObject(
				"INSERT INTO tasks (project_id, title, due_date) VALUES (?, 'Task', '2026-12-31') RETURNING id",
				UUID.class, projectId);

		assertThat(jdbc.queryForObject("SELECT data_type FROM information_schema.columns "
				+ "WHERE table_name = 'tasks' AND column_name = 'due_date'", String.class)).isEqualTo("date");
		assertThat(jdbc.queryForObject("SELECT due_date::text FROM tasks WHERE id = ?", String.class, taskId))
				.isEqualTo("2026-12-31");
	}

	@Test
	void timestampsAreStoredWithTimeZone() {
		List<String> types = jdbc.queryForList("SELECT DISTINCT data_type FROM information_schema.columns "
				+ "WHERE table_schema = 'public' AND column_name IN ('created_at', 'updated_at', 'joined_at') "
				+ "AND table_name IN ('users', 'projects', 'project_members', 'tasks', 'comments')", String.class);

		assertThat(types).containsExactly("timestamp with time zone");
	}

	// ---- deletes ----

	@Test
	void deletingATaskDeletesItsComments() {
		UUID ownerId = user("owner@example.com");
		UUID projectId = project(ownerId);
		UUID taskId = task(projectId);
		UUID otherTaskId = task(projectId);
		comment(taskId, ownerId);
		comment(taskId, ownerId);
		UUID keptComment = comment(otherTaskId, ownerId);

		jdbc.update("DELETE FROM tasks WHERE id = ?", taskId);

		assertThat(jdbc.queryForList("SELECT id FROM comments", UUID.class)).containsExactly(keptComment);
	}

	@Test
	void deletingAProjectDeletesItsMembersTasksAndComments() {
		UUID ownerId = user("owner@example.com");
		UUID projectId = project(ownerId);
		member(projectId, ownerId);
		comment(task(projectId), ownerId);

		jdbc.update("DELETE FROM projects WHERE id = ?", projectId);

		assertThat(count("project_members")).isZero();
		assertThat(count("tasks")).isZero();
		assertThat(count("comments")).isZero();
		assertThat(count("users")).isEqualTo(1);
	}

	@Test
	void usersWithDataCannotBeDeleted() {
		UUID ownerId = user("owner@example.com");
		UUID memberId = user("member@example.com");
		UUID projectId = project(ownerId);
		member(projectId, memberId);
		UUID taskId = task(projectId);
		jdbc.update("UPDATE tasks SET assignee_id = ? WHERE id = ?", memberId, taskId);
		comment(taskId, memberId);

		assertRejectedBy("fk_projects_owner", () -> jdbc.update("DELETE FROM users WHERE id = ?", ownerId));
		assertRejectedBy("users", () -> jdbc.update("DELETE FROM users WHERE id = ?", memberId));
		assertThat(count("users")).isEqualTo(2);
	}

	// ---- indexes and row-level security ----

	@Test
	void foreignKeysAndTaskFiltersAreIndexed() {
		List<String> indexes = jdbc.queryForList(
				"SELECT indexname FROM pg_indexes WHERE schemaname = 'public'", String.class);

		assertThat(indexes).contains(
				"uq_users_email",
				"ix_projects_owner_id",
				"pk_project_members",
				"ix_project_members_user_id",
				"ix_tasks_project_status",
				"ix_tasks_project_priority",
				"ix_tasks_project_created_at",
				"ix_tasks_project_due_date",
				"ix_tasks_assignee_id",
				"ix_comments_task_created_at",
				"ix_comments_author_id");
	}

	@Test
	void rowLevelSecurityIsEnabledButNotForcedOnEveryTable() {
		List<String> tables = jdbc.query("SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace "
				+ "AND relkind = 'r' AND relrowsecurity AND NOT relforcerowsecurity AND relname <> 'flyway_schema_history'",
				(ResultSet rs, int i) -> rs.getString(1));

		assertThat(tables).containsExactlyInAnyOrder("users", "projects", "project_members", "tasks", "comments");
		assertThat(count("pg_policies")).isZero();
	}

	@Test
	void rowLevelSecurityHidesRowsFromOtherRolesButNotFromTheOwner() {
		user("alice@example.com");
		// Stands in for Supabase's "anon"/"authenticated" Data API roles: granted SELECT, but no policy.
		jdbc.execute("DO $$ BEGIN CREATE ROLE rls_probe NOLOGIN; EXCEPTION WHEN duplicate_object THEN NULL; END $$");
		jdbc.execute("GRANT USAGE ON SCHEMA public TO rls_probe; GRANT SELECT ON users TO rls_probe");

		Integer visibleToProbe = jdbc.execute((ConnectionCallback<Integer>) connection -> {
			try (var statement = connection.createStatement()) {
				statement.execute("SET ROLE rls_probe");
				try (ResultSet rs = statement.executeQuery("SELECT count(*) FROM users")) {
					rs.next();
					return rs.getInt(1);
				}
				finally {
					statement.execute("RESET ROLE");
				}
			}
		});

		assertThat(visibleToProbe).isZero();
		assertThat(count("users")).isEqualTo(1);
	}

}
