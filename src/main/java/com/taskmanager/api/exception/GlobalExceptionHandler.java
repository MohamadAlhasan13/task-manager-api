package com.taskmanager.api.exception;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every exception into the same {@link ApiError} JSON body while keeping the
 * correct HTTP status code.
 *
 * <p>Extends Spring's {@link ResponseEntityExceptionHandler}, which already maps each MVC
 * exception to its status (405 + {@code Allow}, 415 + {@code Accept}, 400 for missing or
 * mistyped parameters, any {@link ResponseStatusException} status, ...). This class only
 * replaces the response body, so new framework exceptions keep their status without changes
 * here. Only unknown exceptions become 500, and they never expose internal details.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	static final String VALIDATION_FAILED = "Validation failed";

	// ---- 400 validation errors: include field errors ----------------------------------

	@Override
	protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		ex.getBindingResult().getFieldErrors()
				.forEach(fe -> fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
		ex.getBindingResult().getGlobalErrors()
				.forEach(ge -> fieldErrors.putIfAbsent(ge.getObjectName(), ge.getDefaultMessage()));
		return handleExceptionInternal(ex, body(status, VALIDATION_FAILED, request, fieldErrors), headers, status,
				request);
	}

	@Override
	protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
			HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		ex.getParameterValidationResults().forEach(result -> {
			String name = result.getMethodParameter().getParameterName();
			result.getResolvableErrors().forEach(error -> fieldErrors.putIfAbsent(
					name != null ? name : "parameter", error.getDefaultMessage()));
		});
		return handleExceptionInternal(ex, body(status, VALIDATION_FAILED, request, fieldErrors), headers, status,
				request);
	}

	// ---- Security exceptions thrown inside controllers/services (e.g. @PreAuthorize) ----

	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, NativeWebRequest request) {
		return respond(ex, HttpStatus.FORBIDDEN, "Access denied", request);
	}

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<Object> handleAuthentication(AuthenticationException ex, NativeWebRequest request) {
		return respond(ex, HttpStatus.UNAUTHORIZED, "Authentication required", request);
	}

	// ---- 409 when two requests change the same row at the same time (D-43) -----------

	static final String CHANGED_CONCURRENTLY = "This item was changed by someone else. Reload it and try again.";

	@ExceptionHandler(ObjectOptimisticLockingFailureException.class)
	ResponseEntity<Object> handleOptimisticLock(ObjectOptimisticLockingFailureException ex,
			NativeWebRequest request) {
		return respond(ex, HttpStatus.CONFLICT, CHANGED_CONCURRENTLY, request);
	}

	// ---- Anything else ---------------------------------------------------------------

	@ExceptionHandler(Exception.class)
	ResponseEntity<Object> handleUnexpected(Exception ex, NativeWebRequest request) {
		if (ex instanceof ErrorResponse errorResponse) {
			// A framework exception that already knows its status: keep it.
			return respond(ex, errorResponse.getStatusCode(), null, request);
		}
		return respond(ex, HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", request);
	}

	/**
	 * Every handled exception ends here: replace Spring's default ProblemDetail body with
	 * {@link ApiError}, keeping the status code and headers chosen by Spring.
	 */
	@Override
	protected @Nullable ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body,
			HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
		if (statusCode.is5xxServerError()) {
			log.error("Request {} failed", path(request), ex);
		}
		else {
			log.debug("Request {} rejected with {}: {}", path(request), statusCode.value(), ex.getMessage());
		}
		Object apiError = body instanceof ApiError ? body : body(statusCode, messageFor(ex, statusCode), request, null);
		return super.handleExceptionInternal(ex, apiError, headers, statusCode, request);
	}

	private ResponseEntity<Object> respond(Exception ex, HttpStatusCode status, @Nullable String message,
			NativeWebRequest request) {
		Object body = body(status, message != null ? message : messageFor(ex, status), request, null);
		ResponseEntity<Object> response = handleExceptionInternal(ex, body, new HttpHeaders(), status, request);
		return response != null ? response : ResponseEntity.status(status).build();
	}

	/** Client-safe messages: never echo exception text that could contain internals. */
	static String messageFor(Exception ex, HttpStatusCode status) {
		return switch (ex) {
			case ResponseStatusException rse when rse.getReason() != null -> rse.getReason();
			case HttpMessageNotReadableException e -> "Malformed request body";
			case NoResourceFoundException e -> "Resource not found";
			case HttpRequestMethodNotSupportedException e -> "Method " + e.getMethod() + " is not supported here";
			case HttpMediaTypeNotSupportedException e -> "Unsupported content type";
			case MissingServletRequestParameterException e -> "Missing required parameter '" + e.getParameterName() + "'";
			case TypeMismatchException e when e.getPropertyName() != null ->
				"Invalid value for parameter '" + e.getPropertyName() + "'";
			default -> reasonPhrase(status);
		};
	}

	private static ApiError body(HttpStatusCode status, String message, WebRequest request,
			@Nullable Map<String, String> fieldErrors) {
		return new ApiError(Instant.now(), status.value(), reasonPhrase(status), message, path(request), fieldErrors);
	}

	/** Works for non-standard codes too ({@code HttpStatus.valueOf} would throw). */
	private static String reasonPhrase(HttpStatusCode status) {
		HttpStatus known = HttpStatus.resolve(status.value());
		return known != null ? known.getReasonPhrase() : "HTTP " + status.value();
	}

	private static String path(WebRequest request) {
		return request instanceof ServletWebRequest swr ? swr.getRequest().getRequestURI() : "";
	}

}
