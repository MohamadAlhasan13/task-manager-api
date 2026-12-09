package com.taskmanager.api.security;

import com.taskmanager.api.exception.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Limits how many requests one client IP can send per minute (decision D-41).
 * <ul>
 * <li><b>auth</b>: {@code POST /api/auth/register} and {@code /api/auth/login}, a low limit
 * against password guessing and mass sign-ups;</li>
 * <li><b>api</b>: every other {@code /api} request, a high limit against floods.</li>
 * </ul>
 * {@code GET /api/health} and CORS preflights are not counted. Over the limit the client gets
 * {@code 429} in the usual {@link ApiError} format with a {@code Retry-After} header.
 * <p>
 * Counting uses fixed one-minute windows kept in memory, which is enough for one instance. With
 * several instances the limit applies per instance; a shared store (for example Redis) or the
 * hosting platform's limiter would be needed then. Runs before Spring Security, so rejected
 * requests never reach JWT checks or BCrypt.
 */
public class RateLimitFilter extends OncePerRequestFilter {

	static final String MESSAGE = "Too many requests, please try again later";

	private static final long WINDOW_MILLIS = 60_000;

	private final RateLimitProperties properties;

	private final Clock clock;

	private final ObjectMapper objectMapper;

	private final Map<String, Window> windows = new ConcurrentHashMap<>();

	private final AtomicLong lastCleanup = new AtomicLong();

	public RateLimitFilter(RateLimitProperties properties, Clock clock, ObjectMapper objectMapper) {
		this.properties = properties;
		this.clock = clock;
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI();
		return !properties.enabled()
				|| !path.startsWith("/api/")
				|| HttpMethod.OPTIONS.matches(request.getMethod())
				|| (HttpMethod.GET.matches(request.getMethod()) && path.equals("/api/health"));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean auth = isAuthRequest(request);
		int limit = auth ? properties.authPerMinute() : properties.apiPerMinute();
		long now = clock.millis();
		long windowStart = now - (now % WINDOW_MILLIS);
		removeOldWindows(windowStart);

		String key = (auth ? "auth|" : "api|") + request.getRemoteAddr();
		Window window = windows.compute(key,
				(k, current) -> current == null || current.start != windowStart ? new Window(windowStart) : current);
		long used = window.count.incrementAndGet();

		response.setHeader("X-RateLimit-Limit", Integer.toString(limit));
		response.setHeader("X-RateLimit-Remaining", Long.toString(Math.max(0, limit - used)));
		if (used > limit) {
			long retryAfterSeconds = Math.max(1, (windowStart + WINDOW_MILLIS - now + 999) / 1000);
			response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
			response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			objectMapper.writeValue(response.getOutputStream(), ApiError.of(HttpStatus.TOO_MANY_REQUESTS.value(),
					HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(), MESSAGE, request.getRequestURI()));
			return;
		}
		chain.doFilter(request, response);
	}

	private static boolean isAuthRequest(HttpServletRequest request) {
		String path = request.getRequestURI();
		return HttpMethod.POST.matches(request.getMethod())
				&& (path.equals("/api/auth/login") || path.equals("/api/auth/register"));
	}

	/** Once per window, forgets the counters of earlier windows so memory stays bounded. */
	private void removeOldWindows(long windowStart) {
		long previous = lastCleanup.get();
		if (previous != windowStart && lastCleanup.compareAndSet(previous, windowStart)) {
			windows.values().removeIf(window -> window.start != windowStart);
		}
	}

	int trackedClients() {
		return windows.size();
	}

	private static final class Window {

		private final long start;

		private final AtomicLong count = new AtomicLong();

		private Window(long start) {
			this.start = start;
		}

	}

}
