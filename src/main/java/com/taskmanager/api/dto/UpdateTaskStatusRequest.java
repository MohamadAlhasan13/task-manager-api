package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskStatus;
import jakarta.validation.constraints.NotNull;

/** {@code PATCH /api/tasks/{id}/status}. Any status may change to any other (user story US-15). */
public record UpdateTaskStatusRequest(@NotNull TaskStatus status) {
}
