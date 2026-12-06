package com.taskmanager.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 400 Bad Request for rules that Bean Validation can't express (for example an assignee who isn't a
 * project member). The message is sent to the client as {@code ApiError.message}, so it must be safe to show.
 */
public class BadRequestException extends ResponseStatusException {

	public BadRequestException(String message) {
		super(HttpStatus.BAD_REQUEST, message);
	}

}
