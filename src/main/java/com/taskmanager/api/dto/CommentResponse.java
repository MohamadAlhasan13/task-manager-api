package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

/** A comment with its author and time (spec FR-10). */
public record CommentResponse(UUID id, String body, UserSummary author, Instant createdAt) {
}
