package com.taskmanager.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * {@code PATCH /api/projects/{id}}: only the fields present change.
 * {@code name}, if present, must not be blank. {@code description: ""} removes the description.
 * {@code version} is required: the project's version the client last saw. If the project has changed
 * since, the request gets 409 instead of overwriting the newer change (D-43, D-44).
 */
public record UpdateProjectRequest(
		@Size(max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String name,
		@Size(max = 2000) String description,
		@NotNull @PositiveOrZero Long version) {

	public UpdateProjectRequest {
		name = name == null ? null : name.strip();
	}

}
