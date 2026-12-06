package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.dto.CreateCommentRequest;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.entity.Comment;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.mapper.CommentMapper;
import com.taskmanager.api.mapper.ProjectMapper;
import com.taskmanager.api.repository.CommentRepository;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CommentServiceTest {

	private final CommentRepository comments = mock(CommentRepository.class);

	private final TaskRepository tasks = mock(TaskRepository.class);

	private final UserRepository users = mock(UserRepository.class);

	private final ProjectAccess access = mock(ProjectAccess.class);

	private final CommentService service = new CommentService(comments, tasks, users, access,
			new CommentMapper(new ProjectMapper()));

	private final User owner = user("Olivia");

	private final User bob = user("Bob");

	private final Project project = new Project(owner, "Website", null);

	private final Task task = new Task(project, "Review");

	private final UUID taskId = UUID.randomUUID();

	CommentServiceTest() {
		ReflectionTestUtils.setField(project, "id", UUID.randomUUID());
		ReflectionTestUtils.setField(task, "id", taskId);
		when(tasks.findWithDetailsById(taskId)).thenReturn(Optional.of(task));
		when(access.requireMember(project, bob.getId(), TaskService.TASK_NOT_FOUND))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.MEMBER));
		when(users.findById(bob.getId())).thenReturn(Optional.of(bob));
		when(comments.saveAndFlush(any(Comment.class))).thenAnswer(call -> call.getArgument(0));
	}

	private static User user(String name) {
		User user = new User(name, name.toLowerCase() + "@example.com", "hash");
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	@Test
	void aMemberAddsACommentAsTheAuthor() {
		CommentResponse added = service.add(taskId, bob.getId(), new CreateCommentRequest("  Looks good \n"));

		assertThat(added.body()).isEqualTo("Looks good");
		assertThat(added.author().id()).isEqualTo(bob.getId());
		assertThat(added.author().name()).isEqualTo("Bob");
	}

	@Test
	void listReturnsTheRepositoryOrder() {
		when(comments.findAllWithAuthorByTaskId(taskId))
				.thenReturn(List.of(new Comment(task, owner, "First"), new Comment(task, bob, "Second")));

		assertThat(service.list(taskId, bob.getId())).extracting(CommentResponse::body)
				.containsExactly("First", "Second");
	}

	@Test
	void anArchivedProjectsTaskCantGetNewComments() {
		project.setArchived(true);

		assertThatThrownBy(() -> service.add(taskId, bob.getId(), new CreateCommentRequest("Late")))
				.isInstanceOf(ConflictException.class);
		verify(comments, never()).saveAndFlush(any());
		assertThat(service.list(taskId, bob.getId())).isEmpty();
	}

	@Test
	void anUnknownTaskOrAnOutsiderGets404() {
		assertThatThrownBy(() -> service.list(UUID.randomUUID(), bob.getId())).isInstanceOf(NotFoundException.class)
				.hasMessageContaining("Task not found");

		UUID outsider = UUID.randomUUID();
		when(access.requireMember(project, outsider, TaskService.TASK_NOT_FOUND))
				.thenThrow(new NotFoundException(TaskService.TASK_NOT_FOUND));
		assertThatThrownBy(() -> service.add(taskId, outsider, new CreateCommentRequest("Hi")))
				.isInstanceOf(NotFoundException.class);
		verify(comments, never()).saveAndFlush(any());
	}

}
