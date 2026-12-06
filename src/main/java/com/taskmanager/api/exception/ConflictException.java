package com.taskmanager.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 409 Conflict: duplicate email, already a member, change to an archived project, ...
 * The message is sent to the client as {@code ApiError.message}, so it must be safe to show.
 */
public class ConflictException extends ResponseStatusException {

	public ConflictException(String message) {
		super(HttpStatus.CONFLICT, message);
	}

}
