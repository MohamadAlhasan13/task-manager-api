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
import com.taskmanager.api.dto.UpdateCommentRequest;
import com.taskmanager.api.entity.Comment;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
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

	private Comment existing(User author, Task on) {
		Comment comment = new Comment(on, author, "Original");
		ReflectionTestUtils.setField(comment, "id", UUID.randomUUID());
		when(comments.findById(comment.getId())).thenReturn(Optional.of(comment));
		return comment;
	}

	@Test
	void theAuthorEditsTheirCommentWithTheCurrentVersion() {
		Comment comment = existing(bob, task);

		CommentResponse edited = service.edit(taskId, comment.getId(), bob.getId(),
				new UpdateCommentRequest("  Better wording ", 0L));

		assertThat(edited.body()).isEqualTo("Better wording");
		assertThat(edited.editedAt()).isNotNull();
		assertThat(comment.getBody()).isEqualTo("Better wording");
		verify(comments).flush();
	}

	@Test
	void aStaleVersionIs409AndChangesNothing() {
		Comment comment = existing(bob, task);

		assertThatThrownBy(() -> service.edit(taskId, comment.getId(), bob.getId(), new UpdateCommentRequest("New", 3L)))
				.isInstanceOf(ConflictException.class).hasMessageContaining(CommentService.COMMENT_CHANGED);
		assertThat(comment.getBody()).isEqualTo("Original");
		assertThat(comment.getEditedAt()).isNull();
	}

	@Test
	void theAuthorDeletesTheirComment() {
		Comment comment = existing(bob, task);

		service.delete(taskId, comment.getId(), bob.getId());

		verify(comments).delete(comment);
		verify(comments).flush();
	}

	@Test
	void nobodyElseCanChangeAComment_notEvenTheOwner() {
		Comment comment = existing(bob, task);
		when(access.requireMember(project, owner.getId(), TaskService.TASK_NOT_FOUND))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));

		assertThatThrownBy(() -> service.edit(taskId, comment.getId(), owner.getId(), new UpdateCommentRequest("X", 0L)))
				.isInstanceOf(ForbiddenException.class).hasMessageContaining(CommentService.AUTHOR_ONLY);
		assertThatThrownBy(() -> service.delete(taskId, comment.getId(), owner.getId()))
				.isInstanceOf(ForbiddenException.class);
		assertThat(comment.getBody()).isEqualTo("Original");
		verify(comments, never()).delete(any());
	}

	@Test
	void aCommentOnAnotherTaskOrAMissingCommentIs404() {
		Task otherTask = new Task(project, "Other");
		ReflectionTestUtils.setField(otherTask, "id", UUID.randomUUID());
		Comment elsewhere = existing(bob, otherTask);

		assertThatThrownBy(() -> service.delete(taskId, elsewhere.getId(), bob.getId()))
				.isInstanceOf(NotFoundException.class).hasMessageContaining(CommentService.COMMENT_NOT_FOUND);
		assertThatThrownBy(() -> service.delete(taskId, UUID.randomUUID(), bob.getId()))
				.isInstanceOf(NotFoundException.class).hasMessageContaining(CommentService.COMMENT_NOT_FOUND);
		verify(comments, never()).delete(any());
	}

	@Test
	void commentsOfAnArchivedProjectCantBeEditedOrDeleted() {
		Comment comment = existing(bob, task);
		project.setArchived(true);

		assertThatThrownBy(() -> service.edit(taskId, comment.getId(), bob.getId(), new UpdateCommentRequest("X", 0L)))
				.isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> service.delete(taskId, comment.getId(), bob.getId()))
				.isInstanceOf(ConflictException.class);
		assertThat(comment.getBody()).isEqualTo("Original");
		verify(comments, never()).delete(any());
	}

}
