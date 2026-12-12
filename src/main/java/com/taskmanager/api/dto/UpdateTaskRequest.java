package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskPriority;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code PATCH /api/tasks/{id}} (owner only). Only the fields present in the JSON change:
 * a field that is left out stays as it is, and {@code null} clears {@code description},
 * {@code assigneeId} or {@code dueDate}. {@code title} and {@code priority} are required, so
 * {@code null} is rejected for them. The status has its own endpoint. {@code version} is required:
 * the task's version the client last saw; if the task has changed since, the request gets 409 (D-43, D-44).
 *
 * <p>A class with setters rather than a record: Jackson calls a setter only when the property is in
 * the JSON (also for an explicit {@code null}), which is how "left out" and "null" are told apart.
 */
public class UpdateTaskRequest {

	@Size(max = 200)
	@Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
	private String title;

	@Size(max = 5000)
	private String description;

	private UUID assigneeId;

	private TaskPriority priority;

	private LocalDate dueDate;

	@NotNull
	@PositiveOrZero
	private Long version;

	private boolean hasTitle;

	private boolean hasDescription;

	private boolean hasAssigneeId;

	private boolean hasPriority;

	private boolean hasDueDate;

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title == null ? null : title.strip();
		this.hasTitle = true;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
		this.hasDescription = true;
	}

	public UUID getAssigneeId() {
		return assigneeId;
	}

	public void setAssigneeId(UUID assigneeId) {
		this.assigneeId = assigneeId;
		this.hasAssigneeId = true;
	}

	public TaskPriority getPriority() {
		return priority;
	}

	public void setPriority(TaskPriority priority) {
		this.priority = priority;
		this.hasPriority = true;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public void setDueDate(LocalDate dueDate) {
		this.dueDate = dueDate;
		this.hasDueDate = true;
	}

	public Long getVersion() {
		return version;
	}

	public void setVersion(Long version) {
		this.version = version;
	}

	public boolean hasTitle() {
		return hasTitle;
	}

	public boolean hasDescription() {
		return hasDescription;
	}

	public boolean hasAssigneeId() {
		return hasAssigneeId;
	}

	public boolean hasPriority() {
		return hasPriority;
	}

	public boolean hasDueDate() {
		return hasDueDate;
	}

}
