package com.taskmanager.api.repository;

import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import java.util.UUID;

/**
 * Task list filters (spec FR-09). A null field means "no filter". {@code unassigned} selects tasks
 * with no assignee and can't be combined with {@code assigneeId}.
 *
 * @param titleContains text the title must contain, ignoring case
 */
public record TaskFilter(String titleContains, TaskStatus status, TaskPriority priority, UUID assigneeId,
		boolean unassigned) {

	public static TaskFilter none() {
		return new TaskFilter(null, null, null, null, false);
	}

}
