package com.taskmanager.api.exception;

import java.time.Instant;
import java.util.Map;

/**
 * The single error shape returned by every endpoint.
 *
 * @param fieldErrors field name to message; only present for 400 validation errors
 */
public record ApiError(
		Instant timestamp,
		int status,
		String error,
		String message,
		String path,
		Map<String, String> fieldErrors) {

	public static ApiError of(int status, String error, String message, String path) {
		return new ApiError(Instant.now(), status, error, message, path, null);
	}

}
