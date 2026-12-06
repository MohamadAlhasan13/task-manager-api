package com.taskmanager.api.dto;

import com.taskmanager.api.dto.validation.MaxUtf8Bytes;
import com.taskmanager.api.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * {@code POST /api/auth/register}. Name and email are normalized before validation (name trimmed,
 * email trimmed and lowercased); the password is kept exactly as typed.
 */
public record RegisterRequest(
		@NotBlank @Size(max = 100) String name,
		@NotBlank @Email @Size(max = 254) String email,
		@NotBlank @Size(min = 8, max = 72) @MaxUtf8Bytes(72) String password) {

	public RegisterRequest {
		name = name == null ? null : name.strip();
		email = User.normalizeEmail(email);
	}

	@Override
	public String toString() {
		return "RegisterRequest[name=" + name + ", email=" + email + ", password=***]";
	}

}
