package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code POST /api/projects/{id}/tasks}. The title is trimmed; a blank description is stored as none.
 * {@code priority} defaults to MEDIUM. Past due dates are allowed (needed to record overdue work).
 */
public record CreateTaskRequest(
		@NotBlank @Size(max = 200) String title,
		@Size(max = 5000) String description,
		UUID assigneeId,
		TaskPriority priority,
		LocalDate dueDate) {

	public CreateTaskRequest {
		title = title == null ? null : title.strip();
		description = Texts.blankToNull(description);
	}

}
