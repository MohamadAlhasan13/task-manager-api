package com.taskmanager.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 403 Forbidden: a project member trying an action their role doesn't allow (e.g. a member
 * editing the project). Non-members get {@link NotFoundException} instead (decision D-09).
 * The message is sent to the client as {@code ApiError.message}, so it must be safe to show.
 */
public class ForbiddenException extends ResponseStatusException {

	public ForbiddenException(String message) {
		super(HttpStatus.FORBIDDEN, message);
	}

}
