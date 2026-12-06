package com.taskmanager.api.dto;

import com.taskmanager.api.entity.User;
import jakarta.validation.constraints.NotBlank;

/** {@code POST /api/auth/login}. Only presence is validated: wrong values are a 401, not a 400. */
public record LoginRequest(@NotBlank String email, @NotBlank String password) {

	public LoginRequest {
		email = User.normalizeEmail(email);
	}

	@Override
	public String toString() {
		return "LoginRequest[email=" + email + ", password=***]";
	}

}
