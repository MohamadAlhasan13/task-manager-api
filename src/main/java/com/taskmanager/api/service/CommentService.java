package com.taskmanager.api.service;

import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.dto.CreateCommentRequest;
import com.taskmanager.api.dto.UpdateCommentRequest;
import com.taskmanager.api.entity.Comment;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.mapper.CommentMapper;
import com.taskmanager.api.repository.CommentRepository;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Task comments (spec FR-10). Any member, owner included, may read and add comments, and edit or
 * delete their own (D-48). Outsiders get 404 "Task not found"; changing comments on an archived
 * project's task is a 409 (decision D-22). Checks run in the usual order: 404, then 409, then 403.
 */
@Service
public class CommentService {

	static final String COMMENT_NOT_FOUND = "Comment not found";

	static final String AUTHOR_ONLY = "Only the author can change this comment";

	static final String COMMENT_CHANGED = "This comment was changed since you opened it. Reload it and try again.";

	private final CommentRepository comments;

	private final TaskRepository tasks;

	private final UserRepository users;

	private final ProjectAccess access;

	private final CommentMapper mapper;

	public CommentService(CommentRepository comments, TaskRepository tasks, UserRepository users,
			ProjectAccess access, CommentMapper mapper) {
		this.comments = comments;
		this.tasks = tasks;
		this.users = users;
		this.access = access;
		this.mapper = mapper;
	}

	/** Oldest first. Comments of an archived project stay readable. */
	@Transactional(readOnly = true)
	public List<CommentResponse> list(UUID taskId, UUID userId) {
		Task task = load(taskId);
		access.requireMember(task.getProject(), userId, TaskService.TASK_NOT_FOUND);
		return comments.findAllWithAuthorByTaskId(taskId).stream().map(mapper::toResponse).toList();
	}

	@Transactional
	public CommentResponse add(UUID taskId, UUID userId, CreateCommentRequest request) {
		Task task = load(taskId);
		access.requireMember(task.getProject(), userId, TaskService.TASK_NOT_FOUND).requireNotArchived();
		User author = users.findById(userId).orElseThrow(() -> new UnauthorizedException("Authentication required"));
		return mapper.toResponse(comments.saveAndFlush(new Comment(task, author, request.body())));
	}

	/** The author replaces the text; {@code version} must match (D-43, D-44). */
	@Transactional
	public CommentResponse edit(UUID taskId, UUID commentId, UUID userId, UpdateCommentRequest request) {
		Comment comment = ownComment(taskId, commentId, userId);
		if (request.version() != comment.getVersion()) {
			throw new ConflictException(COMMENT_CHANGED);
		}
		comment.edit(request.body());
		comments.flush();
		return mapper.toResponse(comment);
	}

	/** The author deletes the comment. */
	@Transactional
	public void delete(UUID taskId, UUID commentId, UUID userId) {
		Comment comment = ownComment(taskId, commentId, userId);
		comments.delete(comment);
		comments.flush();
	}

	/**
	 * 404 if the task is hidden or the comment isn't on it, 409 if the project is archived, 403 if
	 * the user didn't write the comment (the project owner included).
	 */
	private Comment ownComment(UUID taskId, UUID commentId, UUID userId) {
		Task task = load(taskId);
		ProjectAccess.Access access = this.access.requireMember(task.getProject(), userId, TaskService.TASK_NOT_FOUND);
		Comment comment = comments.findById(commentId)
				.filter(found -> found.getTask().getId().equals(taskId))
				.orElseThrow(() -> new NotFoundException(COMMENT_NOT_FOUND));
		access.requireNotArchived();
		if (!comment.getAuthor().getId().equals(userId)) {
			throw new ForbiddenException(AUTHOR_ONLY);
		}
		return comment;
	}

	private Task load(UUID taskId) {
		return tasks.findWithDetailsById(taskId).orElseThrow(() -> new NotFoundException(TaskService.TASK_NOT_FOUND));
	}

}
