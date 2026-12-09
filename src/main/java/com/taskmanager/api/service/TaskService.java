package com.taskmanager.api.service;

import com.taskmanager.api.dto.CreateTaskRequest;
import com.taskmanager.api.dto.PageResponse;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.dto.Texts;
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
import com.taskmanager.api.mapper.TaskMapper;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.TaskFilter;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.TaskSpecifications;
import com.taskmanager.api.repository.UserRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tasks (spec FR-06 to FR-09). Same check order as projects (decision D-22): 404 when the task is
 * missing or the user isn't a member of its project, then 409 when the project is archived, then 403.
 */
@Service
public class TaskService {

	static final String TASK_NOT_FOUND = "Task not found";

	static final String ASSIGNEE_NOT_MEMBER = "Assignee must be a member of this project";

	static final String OWNER_OR_ASSIGNEE = "Only the project owner or the assignee can change the status";

	static final String TASK_CHANGED = "This task was changed by someone else. Reload it and try again.";

	private final TaskRepository tasks;

	private final ProjectMemberRepository members;

	private final UserRepository users;

	private final ProjectAccess access;

	private final TaskMapper mapper;

	public TaskService(TaskRepository tasks, ProjectMemberRepository members, UserRepository users,
			ProjectAccess access, TaskMapper mapper) {
		this.tasks = tasks;
		this.members = members;
		this.users = users;
		this.access = access;
		this.mapper = mapper;
	}

	/** Owner only. New tasks start as TODO; priority defaults to MEDIUM. */
	@Transactional
	public TaskResponse create(UUID projectId, UUID userId, CreateTaskRequest request) {
		Project project = access.requireOwnerToChange(projectId, userId).project();
		Task task = new Task(project, request.title());
		task.setDescription(request.description());
		task.setPriority(request.priority() == null ? TaskPriority.MEDIUM : request.priority());
		task.setDueDate(request.dueDate());
		task.setAssignee(request.assigneeId() == null ? null : memberOf(project, request.assigneeId()));
		return mapper.toResponse(tasks.saveAndFlush(task));
	}

	/** Any member. Archived projects stay readable. */
	@Transactional(readOnly = true)
	public PageResponse<TaskResponse> list(UUID projectId, UUID userId, TaskFilter filter, TaskSort sort, int page,
			int size) {
		access.requireMember(projectId, userId);
		PageRequest pageRequest = PageRequest.of(page, size, sort.toSort());
		return PageResponse.of(tasks.findAll(TaskSpecifications.inProjectMatching(projectId, filter), pageRequest),
				mapper::toResponse);
	}

	@Transactional(readOnly = true)
	public TaskResponse get(UUID taskId, UUID userId) {
		Task task = load(taskId);
		access.requireMember(task.getProject(), userId, TASK_NOT_FOUND);
		return mapper.toResponse(task);
	}

	/** Owner only. Changes only the fields present in the request; see {@link UpdateTaskRequest}. */
	@Transactional
	public TaskResponse update(UUID taskId, UUID userId, UpdateTaskRequest request) {
		Task task = load(taskId);
		access.requireMember(task.getProject(), userId, TASK_NOT_FOUND).requireNotArchived().requireOwner();
		requireVersion(task, request.getVersion());
		if (request.hasTitle()) {
			if (request.getTitle() == null) {
				throw new BadRequestException("title can't be null");
			}
			task.setTitle(request.getTitle());
		}
		if (request.hasDescription()) {
			task.setDescription(Texts.blankToNull(request.getDescription()));
		}
		if (request.hasPriority()) {
			if (request.getPriority() == null) {
				throw new BadRequestException("priority can't be null");
			}
			task.setPriority(request.getPriority());
		}
		if (request.hasDueDate()) {
			task.setDueDate(request.getDueDate());
		}
		if (request.hasAssigneeId()) {
			task.setAssignee(request.getAssigneeId() == null ? null : memberOf(task.getProject(), request.getAssigneeId()));
		}
		tasks.flush();
		return mapper.toResponse(task);
	}

	/** The owner, or the member the task is assigned to (FR-07). Any status may change to any other. */
	@Transactional
	public TaskResponse changeStatus(UUID taskId, UUID userId, TaskStatus status) {
		return changeStatus(taskId, userId, status, null);
	}

	/**
	 * Like {@link #changeStatus(UUID, UUID, TaskStatus)}, but with the task {@code version} the client last
	 * saw (optional, D-43).
	 */
	@Transactional
	public TaskResponse changeStatus(UUID taskId, UUID userId, TaskStatus status, Long version) {
		Task task = load(taskId);
		ProjectAccess.Access a = access.requireMember(task.getProject(), userId, TASK_NOT_FOUND).requireNotArchived();
		boolean isAssignee = task.getAssignee() != null && task.getAssignee().getId().equals(userId);
		if (!a.isOwner() && !isAssignee) {
			throw new ForbiddenException(OWNER_OR_ASSIGNEE);
		}
		requireVersion(task, version);
		task.setStatus(status);
		tasks.flush();
		return mapper.toResponse(task);
	}

	/** Owner only. The database deletes the task's comments with it ({@code ON DELETE CASCADE}). */
	@Transactional
	public void delete(UUID taskId, UUID userId) {
		Task task = load(taskId);
		access.requireMember(task.getProject(), userId, TASK_NOT_FOUND).requireNotArchived().requireOwner();
		tasks.delete(task);
		tasks.flush();
	}

	private Task load(UUID taskId) {
		return tasks.findWithDetailsById(taskId).orElseThrow(() -> new NotFoundException(TASK_NOT_FOUND));
	}

	/** The assignee must be a member of the task's project (spec section 8). */
	private User memberOf(Project project, UUID assigneeId) {
		if (!members.existsById(new ProjectMemberId(project.getId(), assigneeId))) {
			throw new BadRequestException(ASSIGNEE_NOT_MEMBER);
		}
		return users.findById(assigneeId).orElseThrow(() -> new BadRequestException(ASSIGNEE_NOT_MEMBER));
	}

	/** How the task list is sorted: by created date or due date. Tasks without a due date come last. */
	public record TaskSort(Field field, Sort.Direction direction) {

		public enum Field {
			CREATED_AT("createdAt"), DUE_DATE("dueDate");

			private final String property;

			Field(String property) {
				this.property = property;
			}

		}

		public static final TaskSort DEFAULT = new TaskSort(Field.CREATED_AT, Sort.Direction.DESC);

		/**
		 * Parses {@code createdAt}, {@code dueDate}, optionally followed by {@code ,asc} or {@code ,desc}
		 * (default asc). Anything else is a 400.
		 */
		public static TaskSort parse(String value) {
			if (value == null || value.isBlank()) {
				return DEFAULT;
			}
			String[] parts = value.strip().split("\\s*,\\s*", -1);
			if (parts.length > 2) {
				throw invalid();
			}
			Field field = switch (parts[0]) {
				case "createdAt" -> Field.CREATED_AT;
				case "dueDate" -> Field.DUE_DATE;
				default -> throw invalid();
			};
			Sort.Direction direction = Sort.Direction.ASC;
			if (parts.length == 2) {
				direction = Sort.Direction.fromOptionalString(parts[1]).orElseThrow(TaskSort::invalid);
			}
			return new TaskSort(field, direction);
		}

		/** Ties are broken by id so that pages don't overlap or skip tasks. */
		Sort toSort() {
			Sort.Order main = new Sort.Order(direction, field.property, Sort.NullHandling.NULLS_LAST);
			return Sort.by(main, Sort.Order.asc("id"));
		}

		private static BadRequestException invalid() {
			return new BadRequestException("sort must be createdAt or dueDate, optionally followed by ,asc or ,desc");
		}

	}

	/**
	 * Optimistic locking, step 1 (D-43): if the client sent the version it last saw and the task has changed
	 * since, refuse instead of overwriting the newer change. Step 2 is Hibernate's own {@code @Version} check
	 * when the update is written, which catches two requests that overlap on the server.
	 */
	private static void requireVersion(Task task, Long expectedVersion) {
		if (expectedVersion != null && expectedVersion != task.getVersion()) {
			throw new ConflictException(TASK_CHANGED);
		}
	}

}
