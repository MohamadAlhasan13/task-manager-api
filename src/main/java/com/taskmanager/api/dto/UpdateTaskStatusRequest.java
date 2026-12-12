package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * {@code PATCH /api/tasks/{id}/status}. Any status may change to any other (user story US-15).
 *
 * @param version required: the task's {@code version} the client last saw. If the task has changed
 *        since, the request gets 409 instead of overwriting the newer change (D-43, D-44).
 */
public record UpdateTaskStatusRequest(@NotNull TaskStatus status, @NotNull @PositiveOrZero Long version) {

}
