package com.taskmanager.api.controller;

import com.taskmanager.api.dto.CreateTaskRequest;
import com.taskmanager.api.dto.PageResponse;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.dto.UpdateTaskRequest;
import com.taskmanager.api.dto.UpdateTaskStatusRequest;
import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.exception.BadRequestException;
import com.taskmanager.api.repository.TaskFilter;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.TaskService;
import com.taskmanager.api.service.TaskService.TaskSort;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TaskController {

	static final int MAX_PAGE_SIZE = 100;

	private final TaskService taskService;

	private final CurrentUser currentUser;

	public TaskController(TaskService taskService, CurrentUser currentUser) {
		this.taskService = taskService;
		this.currentUser = currentUser;
	}

	/**
	 * Search, filter, sort and paginate a project's tasks (FR-09). Filters are combined.
	 * {@code assigneeId=none} selects unassigned tasks.
	 */
	@GetMapping("/api/projects/{projectId}/tasks")
	public PageResponse<TaskResponse> list(@PathVariable UUID projectId,
			@RequestParam(required = false) @Size(max = 200) String q,
			@RequestParam(required = false) TaskStatus status,
			@RequestParam(required = false) TaskPriority priority,
			@RequestParam(required = false) String assigneeId,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
			@RequestParam(required = false) String sort) {
		TaskFilter filter = toFilter(q, status, priority, assigneeId);
		return taskService.list(projectId, currentUser.id(), filter, TaskSort.parse(sort), page, size);
	}

	@PostMapping("/api/projects/{projectId}/tasks")
	public ResponseEntity<TaskResponse> create(@PathVariable UUID projectId,
			@Valid @RequestBody CreateTaskRequest request) {
		TaskResponse created = taskService.create(projectId, currentUser.id(), request);
		return ResponseEntity.created(URI.create("/api/tasks/" + created.id())).body(created);
	}

	@GetMapping("/api/tasks/{id}")
	public TaskResponse get(@PathVariable UUID id) {
		return taskService.get(id, currentUser.id());
	}

	@PatchMapping("/api/tasks/{id}")
	public TaskResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateTaskRequest request) {
		return taskService.update(id, currentUser.id(), request);
	}

	@PatchMapping("/api/tasks/{id}/status")
	public TaskResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody UpdateTaskStatusRequest request) {
		return taskService.changeStatus(id, currentUser.id(), request.status(), request.version());
	}

	@DeleteMapping("/api/tasks/{id}")
	public ResponseEntity<Void> delete(@PathVariable UUID id) {
		taskService.delete(id, currentUser.id());
		return ResponseEntity.noContent().build();
	}

	private static TaskFilter toFilter(String q, TaskStatus status, TaskPriority priority, String assigneeId) {
		String text = q == null || q.isBlank() ? null : q.strip();
		if (assigneeId == null || assigneeId.isBlank()) {
			return new TaskFilter(text, status, priority, null, false);
		}
		if (assigneeId.strip().equalsIgnoreCase("none")) {
			return new TaskFilter(text, status, priority, null, true);
		}
		try {
			return new TaskFilter(text, status, priority, UUID.fromString(assigneeId.strip()), false);
		}
		catch (IllegalArgumentException ex) {
			throw new BadRequestException("assigneeId must be a user id or none");
		}
	}

}
