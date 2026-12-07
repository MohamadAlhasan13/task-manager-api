package com.taskmanager.api.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code PATCH /api/projects/{id}}: only the fields present change.
 * {@code name}, if present, must not be blank. {@code description: ""} removes the description.
 */
public record UpdateProjectRequest(
		@Size(max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String name,
		@Size(max = 2000) String description) {

	public UpdateProjectRequest {
		name = name == null ? null : name.strip();
	}

}
