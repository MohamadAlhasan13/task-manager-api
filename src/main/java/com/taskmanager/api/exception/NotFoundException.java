package com.taskmanager.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 404 Not Found: missing resources, and resources the current user may not see (decision D-09).
 * The message is sent to the client as {@code ApiError.message}, so it must be safe to show.
 */
public class NotFoundException extends ResponseStatusException {

	public NotFoundException(String message) {
		super(HttpStatus.NOT_FOUND, message);
	}

}
