package com.taskmanager.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /api/projects}. The name is trimmed; a blank description is stored as none. */
public record CreateProjectRequest(@NotBlank @Size(max = 100) String name, @Size(max = 2000) String description) {

	public CreateProjectRequest {
		name = name == null ? null : name.strip();
		description = Texts.blankToNull(description);
	}

}
