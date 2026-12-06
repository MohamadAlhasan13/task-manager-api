package com.taskmanager.api.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.taskmanager.api.TestcontainersConfiguration;
import com.taskmanager.api.entity.Comment;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.ProjectMemberId;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.repository.CommentRepository;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.ProjectRepository;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Saves and reloads every entity against the migrated schema. Starting this context also runs
 * Hibernate's {@code ddl-auto: validate}, so a mapping that doesn't match the tables fails here.
 * Each test runs in a transaction that is rolled back.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class EntityMappingTest {

	@Autowired
	private TestEntityManager em;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private UserRepository users;

	@Autowired
	private ProjectRepository projects;

	@Autowired
	private ProjectMemberRepository members;

	@Autowired
	private TaskRepository tasks;

	@Autowired
	private CommentRepository comments;

	private User savedUser(String email) {
		return em.persistFlushFind(new User("Alice", email, "$2a$10$hash"));
	}

	@Test
	void userGetsAnIdCreationTimeAndANormalizedEmail() {
		User saved = users.saveAndFlush(new User("Alice", "  Alice@Example.COM ", "$2a$10$hash"));
		em.clear();

		User reloaded = users.findById(saved.getId()).orElseThrow();

		assertThat(reloaded.getId()).isNotNull();
		assertThat(reloaded.getEmail()).isEqualTo("alice@example.com");
		assertThat(reloaded.getName()).isEqualTo("Alice");
		assertThat(reloaded.getPasswordHash()).isEqualTo("$2a$10$hash");
		assertThat(reloaded.getCreatedAt()).isEqualTo(saved.getCreatedAt()).isBeforeOrEqualTo(Instant.now());
	}

	@Test
	void normalizeEmailTrimsAndLowercases() {
		assertThat(User.normalizeEmail(" Bob@Example.ORG\t")).isEqualTo("bob@example.org");
		assertThat(User.normalizeEmail(null)).isNull();
	}

	@Test
	void projectDefaultsAndUpdatedAtChangesOnUpdate() throws InterruptedException {
		Project saved = projects.saveAndFlush(new Project(savedUser("owner@example.com"), "Website", "Redesign"));
		Instant firstUpdatedAt = saved.getUpdatedAt();

		assertThat(saved.isArchived()).isFalse();
		assertThat(saved.getCreatedAt()).isEqualTo(firstUpdatedAt);

		Thread.sleep(5);
		saved.setArchived(true);
		projects.saveAndFlush(saved);
		em.clear();

		Project reloaded = projects.findById(saved.getId()).orElseThrow();
		assertThat(reloaded.isArchived()).isTrue();
		assertThat(reloaded.getName()).isEqualTo("Website");
		assertThat(reloaded.getDescription()).isEqualTo("Redesign");
		assertThat(reloaded.getOwner().getEmail()).isEqualTo("owner@example.com");
		assertThat(reloaded.getCreatedAt()).isEqualTo(saved.getCreatedAt());
		assertThat(reloaded.getUpdatedAt()).isAfter(firstUpdatedAt);
	}

	@Test
	void membershipUsesTheCompositeKey() {
		User owner = savedUser("owner@example.com");
		Project project = em.persistFlushFind(new Project(owner, "Website", null));

		members.saveAndFlush(new ProjectMember(project, owner));
		em.clear();

		ProjectMember reloaded = members.findById(new ProjectMemberId(project.getId(), owner.getId())).orElseThrow();
		assertThat(reloaded.getProject().getId()).isEqualTo(project.getId());
		assertThat(reloaded.getUser().getId()).isEqualTo(owner.getId());
		assertThat(reloaded.getJoinedAt()).isNotNull();
		assertThat(members.existsById(new ProjectMemberId(project.getId(), java.util.UUID.randomUUID()))).isFalse();
	}

	@Test
	void taskDefaultsToTodoAndMedium() {
		Project project = em.persistFlushFind(new Project(savedUser("owner@example.com"), "Website", null));

		Task saved = tasks.saveAndFlush(new Task(project, "Write docs"));
		em.clear();

		Task reloaded = tasks.findById(saved.getId()).orElseThrow();
		assertThat(reloaded.getStatus()).isEqualTo(TaskStatus.TODO);
		assertThat(reloaded.getPriority()).isEqualTo(TaskPriority.MEDIUM);
		assertThat(reloaded.getAssignee()).isNull();
		assertThat(reloaded.getDueDate()).isNull();
		assertThat(reloaded.getCreatedAt()).isNotNull();
		assertThat(reloaded.getUpdatedAt()).isNotNull();
	}

	@Test
	void taskFieldsRoundTripAndEnumsAreStoredAsText() {
		User owner = savedUser("owner@example.com");
		Project project = em.persistFlushFind(new Project(owner, "Website", null));
		Task task = new Task(project, "Ship release");
		task.setDescription("Before the holidays");
		task.setStatus(TaskStatus.IN_PROGRESS);
		task.setPriority(TaskPriority.HIGH);
		task.setDueDate(LocalDate.of(2026, 12, 31));
		task.setAssignee(owner);

		Task saved = tasks.saveAndFlush(task);
		em.clear();

		Task reloaded = tasks.findById(saved.getId()).orElseThrow();
		assertThat(reloaded.getTitle()).isEqualTo("Ship release");
		assertThat(reloaded.getDescription()).isEqualTo("Before the holidays");
		assertThat(reloaded.getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
		assertThat(reloaded.getPriority()).isEqualTo(TaskPriority.HIGH);
		assertThat(reloaded.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
		assertThat(reloaded.getAssignee().getId()).isEqualTo(owner.getId());
		assertThat(reloaded.getProject().getId()).isEqualTo(project.getId());

		var raw = jdbc.queryForMap("SELECT status, priority, due_date::text AS due FROM tasks WHERE id = ?",
				saved.getId());
		assertThat(raw).containsEntry("status", "IN_PROGRESS").containsEntry("priority", "HIGH")
				.containsEntry("due", "2026-12-31");
	}

	@Test
	void commentKeepsItsTaskAuthorAndTime() {
		User author = savedUser("author@example.com");
		Project project = em.persistFlushFind(new Project(author, "Website", null));
		Task task = em.persistFlushFind(new Task(project, "Review"));

		Comment saved = comments.saveAndFlush(new Comment(task, author, "Looks good"));
		em.clear();

		Comment reloaded = comments.findById(saved.getId()).orElseThrow();
		assertThat(reloaded.getBody()).isEqualTo("Looks good");
		assertThat(reloaded.getTask().getId()).isEqualTo(task.getId());
		assertThat(reloaded.getAuthor().getName()).isEqualTo("Alice");
		assertThat(reloaded.getCreatedAt()).isEqualTo(saved.getCreatedAt());
	}

	@Test
	void entitiesWithTheSameIdAreEqual() {
		User saved = savedUser("owner@example.com");
		em.clear();

		User reloaded = users.findById(saved.getId()).orElseThrow();
		User proxy = em.getEntityManager().getReference(User.class, saved.getId());

		assertThat(reloaded).isEqualTo(saved).hasSameHashCodeAs(saved);
		assertThat(proxy).isEqualTo(reloaded);
		assertThat(new User("A", "a@example.com", "h")).isNotEqualTo(new User("A", "a@example.com", "h"));
	}

}
