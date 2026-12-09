package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

/** A project. {@code version} goes up on every change; send it back in {@code PATCH} to detect conflicts (D-43). */
public record ProjectResponse(UUID id, String name, String description, boolean archived, UserSummary owner,
		ProjectRole myRole, Instant createdAt, Instant updatedAt, long version) {
}
