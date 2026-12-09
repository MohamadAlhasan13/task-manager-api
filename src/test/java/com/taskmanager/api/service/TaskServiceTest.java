package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.CreateTaskRequest;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.dto.UpdateTaskRequest;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMemberId;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.BadRequestException;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.mapper.ProjectMapper;
import com.taskmanager.api.mapper.TaskMapper;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.UserRepository;
import com.taskmanager.api.service.TaskService.TaskSort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

class TaskServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-06T12:00:00Z");

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

	private final TaskRepository tasks = mock(TaskRepository.class);

	private final ProjectMemberRepository members = mock(ProjectMemberRepository.class);

	private final UserRepository users = mock(UserRepository.class);

	private final ProjectAccess access = mock(ProjectAccess.class);

	private final TaskMapper mapper = new TaskMapper(Clock.fixed(NOW, ZoneOffset.UTC), new ProjectMapper());

	private final TaskService service = new TaskService(tasks, members, users, access, mapper);

	private final User owner = user("Olivia Owner");

	private final User bob = user("Bob");

	private final User carol = user("Carol");

	private final Project project = new Project(owner, "Website", null);

	private final UUID projectId = UUID.randomUUID();

	private final Task task = new Task(project, "Write docs");

	private final UUID taskId = UUID.randomUUID();

	TaskServiceTest() {
		ReflectionTestUtils.setField(project, "id", projectId);
		ReflectionTestUtils.setField(task, "id", taskId);
		when(tasks.findWithDetailsById(taskId)).thenReturn(Optional.of(task));
		when(access.requireOwnerToChange(projectId, owner.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));
		givenRole(owner, ProjectRole.OWNER);
		givenRole(bob, ProjectRole.MEMBER);
		givenRole(carol, ProjectRole.MEMBER);
		when(members.existsById(new ProjectMemberId(projectId, bob.getId()))).thenReturn(true);
		when(users.findById(bob.getId())).thenReturn(Optional.of(bob));
		when(tasks.saveAndFlush(any(Task.class))).thenAnswer(call -> call.getArgument(0));
	}

	private void givenRole(User user, ProjectRole role) {
		when(access.requireMember(project, user.getId(), TaskService.TASK_NOT_FOUND))
				.thenReturn(new ProjectAccess.Access(project, role));
	}

	private static User user(String name) {
		User user = new User(name, name.replace(" ", ".").toLowerCase() + "@example.com", "hash");
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	@Test
	void createDefaultsToTodoAndMediumAndAcceptsAMemberAsAssignee() {
		TaskResponse created = service.create(projectId, owner.getId(),
				new CreateTaskRequest("  Ship it ", " ", bob.getId(), null, TODAY));

		assertThat(created.title()).isEqualTo("Ship it");
		assertThat(created.description()).isNull();
		assertThat(created.status()).isEqualTo(TaskStatus.TODO);
		assertThat(created.priority()).isEqualTo(TaskPriority.MEDIUM);
		assertThat(created.assignee().id()).isEqualTo(bob.getId());
	}

	@Test
	void theAssigneeMustBeAProjectMember() {
		assertThatThrownBy(() -> service.create(projectId, owner.getId(),
				new CreateTaskRequest("Ship it", null, carol.getId(), null, null)))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("must be a member");
		verify(tasks, never()).saveAndFlush(any());

		UpdateTaskRequest update = new UpdateTaskRequest();
		update.setAssigneeId(carol.getId());
		assertThatThrownBy(() -> service.update(taskId, owner.getId(), update))
				.isInstanceOf(BadRequestException.class);
		assertThat(task.getAssignee()).isNull();
	}

	@Test
	void updateChangesOnlyTheFieldsSentAndNullClearsOptionalOnes() {
		task.setDescription("Old");
		task.setDueDate(TODAY);
		task.setAssignee(bob);

		UpdateTaskRequest update = new UpdateTaskRequest();
		update.setPriority(TaskPriority.HIGH);
		update.setDueDate(null);
		update.setAssigneeId(null);
		TaskResponse updated = service.update(taskId, owner.getId(), update);

		assertThat(updated.title()).isEqualTo("Write docs");
		assertThat(updated.description()).isEqualTo("Old");
		assertThat(updated.priority()).isEqualTo(TaskPriority.HIGH);
		assertThat(updated.dueDate()).isNull();
		assertThat(updated.assignee()).isNull();
	}

	@Test
	void titleAndPriorityCantBeCleared() {
		UpdateTaskRequest nullTitle = new UpdateTaskRequest();
		nullTitle.setTitle(null);
		assertThatThrownBy(() -> service.update(taskId, owner.getId(), nullTitle))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("title");

		UpdateTaskRequest nullPriority = new UpdateTaskRequest();
		nullPriority.setPriority(null);
		assertThatThrownBy(() -> service.update(taskId, owner.getId(), nullPriority))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("priority");
		assertThat(task.getTitle()).isEqualTo("Write docs");
		assertThat(task.getPriority()).isEqualTo(TaskPriority.MEDIUM);
	}

	@Test
	void onlyTheOwnerEditsOrDeletesButTheAssigneeMayChangeTheStatus() {
		task.setAssignee(bob);

		assertThatThrownBy(() -> service.update(taskId, bob.getId(), new UpdateTaskRequest()))
				.isInstanceOf(ForbiddenException.class);
		assertThatThrownBy(() -> service.delete(taskId, bob.getId())).isInstanceOf(ForbiddenException.class);
		verify(tasks, never()).delete(any(Task.class));

		assertThat(service.changeStatus(taskId, bob.getId(), TaskStatus.IN_PROGRESS).status())
				.isEqualTo(TaskStatus.IN_PROGRESS);
		assertThatThrownBy(() -> service.changeStatus(taskId, carol.getId(), TaskStatus.DONE))
				.isInstanceOf(ForbiddenException.class).hasMessageContaining("owner or the assignee");
		assertThat(service.changeStatus(taskId, owner.getId(), TaskStatus.TODO).status()).isEqualTo(TaskStatus.TODO);
	}

	@Test
	void anArchivedProjectIs409BeforeTheRoleCheck() {
		project.setArchived(true);

		assertThatThrownBy(() -> service.changeStatus(taskId, carol.getId(), TaskStatus.DONE))
				.isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> service.update(taskId, bob.getId(), new UpdateTaskRequest()))
				.isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> service.delete(taskId, owner.getId())).isInstanceOf(ConflictException.class);
	}

	@Test
	void anUnknownTaskIs404() {
		assertThatThrownBy(() -> service.get(UUID.randomUUID(), owner.getId()))
				.isInstanceOf(NotFoundException.class).hasMessage("404 NOT_FOUND \"Task not found\"");
	}

	@Test
	void deleteRemovesTheTask() {
		service.delete(taskId, owner.getId());

		verify(tasks).delete(task);
	}

	@Test
	void overdueMeansDueBeforeTodayInUtcAndNotDone() {
		task.setDueDate(TODAY.minusDays(1));
		assertThat(mapper.isOverdue(task)).isTrue();

		task.setStatus(TaskStatus.DONE);
		assertThat(mapper.isOverdue(task)).isFalse();

		task.setStatus(TaskStatus.IN_PROGRESS);
		task.setDueDate(TODAY);
		assertThat(mapper.isOverdue(task)).isFalse();

		task.setDueDate(null);
		assertThat(mapper.isOverdue(task)).isFalse();
	}

	@Test
	void sortAcceptsCreatedAtOrDueDateWithAnOptionalDirection() {
		assertThat(TaskSort.parse(null)).isEqualTo(TaskSort.DEFAULT);
		assertThat(TaskSort.parse("dueDate")).isEqualTo(new TaskSort(TaskSort.Field.DUE_DATE, Sort.Direction.ASC));
		assertThat(TaskSort.parse("createdAt, DESC"))
				.isEqualTo(new TaskSort(TaskSort.Field.CREATED_AT, Sort.Direction.DESC));

		Sort sort = TaskSort.parse("dueDate,desc").toSort();
		assertThat(sort.getOrderFor("dueDate").getNullHandling()).isEqualTo(Sort.NullHandling.NULLS_LAST);
		assertThat(sort.getOrderFor("id")).isNotNull();

		for (String bad : new String[] { "title", "dueDate,up", "dueDate,asc,x", "due_date" }) {
			assertThatThrownBy(() -> TaskSort.parse(bad)).as(bad).isInstanceOf(BadRequestException.class);
		}
	}

	@Test
	void aStaleVersionIs409AndChangesNothing() {
		ReflectionTestUtils.setField(task, "version", 4L);
		task.setAssignee(bob);
		UpdateTaskRequest edit = new UpdateTaskRequest();
		edit.setTitle("Someone else's old view");
		edit.setVersion(3L);

		assertThatThrownBy(() -> service.update(taskId, owner.getId(), edit))
				.isInstanceOf(ConflictException.class).hasMessage(conflict(TaskService.TASK_CHANGED));
		assertThatThrownBy(() -> service.changeStatus(taskId, bob.getId(), TaskStatus.DONE, 3L))
				.isInstanceOf(ConflictException.class).hasMessage(conflict(TaskService.TASK_CHANGED));
		assertThat(task.getTitle()).isEqualTo("Write docs");
		assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
	}

	@Test
	void theCurrentVersionOrNoVersionIsAccepted() {
		ReflectionTestUtils.setField(task, "version", 4L);
		UpdateTaskRequest edit = new UpdateTaskRequest();
		edit.setTitle("Current view");
		edit.setVersion(4L);

		assertThat(service.update(taskId, owner.getId(), edit).title()).isEqualTo("Current view");
		assertThat(service.changeStatus(taskId, owner.getId(), TaskStatus.DONE, 4L).status()).isEqualTo(TaskStatus.DONE);
		assertThat(service.changeStatus(taskId, owner.getId(), TaskStatus.TODO, null).status()).isEqualTo(TaskStatus.TODO);
	}

	@Test
	void accessRulesComeBeforeTheVersionCheck() {
		ReflectionTestUtils.setField(task, "version", 4L);
		UpdateTaskRequest edit = new UpdateTaskRequest();
		edit.setVersion(3L);
		// A member who may not edit learns nothing about the version.
		assertThatThrownBy(() -> service.update(taskId, bob.getId(), edit)).isInstanceOf(ForbiddenException.class);
	}

	private static String conflict(String message) {
		return "409 CONFLICT \"" + message + "\"";
	}

}
