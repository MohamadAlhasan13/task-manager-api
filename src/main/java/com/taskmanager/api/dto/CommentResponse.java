package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * A comment with its author and time (spec FR-10). {@code editedAt} is null until the author edits it
 * (D-48); {@code version} is sent back when editing it (D-43).
 */
public record CommentResponse(UUID id, String body, UserSummary author, Instant createdAt, Instant editedAt,
		long version) {
}
