package com.taskmanager.api.service;

import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.dto.CreateCommentRequest;
import com.taskmanager.api.entity.Comment;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.User;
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
 * Task comments (spec FR-10). Any member, owner included, may read and add comments. Outsiders get
 * 404 "Task not found"; adding a comment to an archived project's task is a 409 (decision D-22).
 * Comments can't be edited or deleted in V1.
 */
@Service
public class CommentService {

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

	private Task load(UUID taskId) {
		return tasks.findWithDetailsById(taskId).orElseThrow(() -> new NotFoundException(TaskService.TASK_NOT_FOUND));
	}

}
