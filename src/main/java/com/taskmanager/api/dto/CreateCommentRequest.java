package com.taskmanager.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /api/tasks/{id}/comments}. The body is trimmed, then must be 1-2000 characters. */
public record CreateCommentRequest(@NotBlank @Size(max = 2000) String body) {

	public CreateCommentRequest {
		body = body == null ? null : body.strip();
	}

}
