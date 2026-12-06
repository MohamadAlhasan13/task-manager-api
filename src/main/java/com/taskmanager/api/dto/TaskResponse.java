package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A task. {@code assignee} is null when unassigned. {@code overdue} is true when the due date is
 * before today (UTC) and the status isn't DONE.
 */
public record TaskResponse(UUID id, UUID projectId, String title, String description, TaskStatus status,
		TaskPriority priority, LocalDate dueDate, UserSummary assignee, boolean overdue, Instant createdAt,
		Instant updatedAt) {
}
