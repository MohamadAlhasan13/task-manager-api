package com.taskmanager.api.dto;

/**
 * Successful login.
 *
 * @param accessToken the JWT to send as {@code Authorization: Bearer <accessToken>}
 * @param tokenType always {@code "Bearer"}
 * @param expiresIn token lifetime in seconds
 */
public record LoginResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {

	public static LoginResponse bearer(String accessToken, long expiresIn, UserResponse user) {
		return new LoginResponse(accessToken, "Bearer", expiresIn, user);
	}

}
