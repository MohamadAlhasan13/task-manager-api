package com.taskmanager.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * {@code PATCH /api/tasks/{taskId}/comments/{commentId}}: the new text, trimmed, 1-2000 characters.
 * {@code version} is required, as on every change (D-44): the comment's version the client last saw.
 */
public record UpdateCommentRequest(@NotBlank @Size(max = 2000) String body, @NotNull @PositiveOrZero Long version) {

	public UpdateCommentRequest {
		body = body == null ? null : body.strip();
	}

}
