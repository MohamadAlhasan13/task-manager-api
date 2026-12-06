package com.taskmanager.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 401 Unauthorized raised by application code, e.g. wrong login credentials.
 * The message is sent to the client as {@code ApiError.message}, so it must be safe to show.
 */
public class UnauthorizedException extends ResponseStatusException {

	public UnauthorizedException(String message) {
		super(HttpStatus.UNAUTHORIZED, message);
	}

}
