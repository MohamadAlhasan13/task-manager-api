package com.taskmanager.api.mapper;

import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskStatus;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

@Component
public class TaskMapper {

	private final Clock clock;

	private final ProjectMapper projectMapper;

	public TaskMapper(Clock clock, ProjectMapper projectMapper) {
		this.clock = clock;
		this.projectMapper = projectMapper;
	}

	public TaskResponse toResponse(Task task) {
		return new TaskResponse(task.getId(), task.getProject().getId(), task.getTitle(), task.getDescription(),
				task.getStatus(), task.getPriority(), task.getDueDate(),
				task.getAssignee() == null ? null : projectMapper.toSummary(task.getAssignee()), isOverdue(task),
				task.getCreatedAt(), task.getUpdatedAt(), task.getVersion());
	}

	/** Due date before today in UTC (the clock is UTC) and not DONE (spec FR-11). */
	public boolean isOverdue(Task task) {
		return task.getDueDate() != null && task.getStatus() != TaskStatus.DONE
				&& task.getDueDate().isBefore(LocalDate.now(clock));
	}

}
