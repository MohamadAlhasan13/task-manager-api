package com.taskmanager.api.service;

import com.taskmanager.api.dto.DashboardResponse;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.mapper.TaskMapper;
import com.taskmanager.api.repository.StatusCount;
import com.taskmanager.api.repository.TaskRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Project dashboard (spec FR-11): task counts per status, overdue tasks and my open tasks.
 * A few small queries; it never loads all of a project's tasks.
 */
@Service
public class DashboardService {

	/** Most tasks returned in each dashboard list; the totals are returned separately (D-32). */
	public static final int LIST_LIMIT = 50;

	private final TaskRepository tasks;

	private final ProjectAccess access;

	private final TaskMapper mapper;

	private final Clock clock;

	public DashboardService(TaskRepository tasks, ProjectAccess access, TaskMapper mapper, Clock clock) {
		this.tasks = tasks;
		this.access = access;
		this.mapper = mapper;
		this.clock = clock;
	}

	/** Any member; archived projects too. */
	@Transactional(readOnly = true)
	public DashboardResponse get(UUID projectId, UUID userId) {
		access.requireMember(projectId, userId);

		Map<TaskStatus, Long> counts = new EnumMap<>(TaskStatus.class);
		for (TaskStatus status : TaskStatus.values()) {
			counts.put(status, 0L);
		}
		for (StatusCount row : tasks.countByStatus(projectId)) {
			counts.put(row.status(), row.count());
		}

		LocalDate today = LocalDate.now(clock);
		Page<Task> overdue = tasks.findByProject_IdAndStatusNotAndDueDateBefore(projectId, TaskStatus.DONE, today,
				firstPage(Sort.NullHandling.NATIVE));
		Page<Task> mine = tasks.findByProject_IdAndAssignee_IdAndStatusNot(projectId, userId, TaskStatus.DONE,
				firstPage(Sort.NullHandling.NULLS_LAST));

		return new DashboardResponse(projectId, counts, overdue.getTotalElements(), toResponses(overdue),
				mine.getTotalElements(), toResponses(mine));
	}

	/** Soonest due date first (overdue: the oldest), ties by id. */
	private static PageRequest firstPage(Sort.NullHandling nulls) {
		return PageRequest.of(0, LIST_LIMIT,
				Sort.by(new Sort.Order(Sort.Direction.ASC, "dueDate", nulls), Sort.Order.asc("id")));
	}

	private List<TaskResponse> toResponses(Page<Task> page) {
		return page.getContent().stream().map(mapper::toResponse).toList();
	}

}
