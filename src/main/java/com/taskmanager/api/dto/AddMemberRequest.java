package com.taskmanager.api.dto;

import com.taskmanager.api.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /api/projects/{id}/members}: an existing user, by email (trimmed and lowercased). */
public record AddMemberRequest(@NotBlank @Email @Size(max = 254) String email) {

	public AddMemberRequest {
		email = User.normalizeEmail(email);
	}

}
