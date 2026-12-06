package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(UUID id, String name, String description, boolean archived, UserSummary owner,
		ProjectRole myRole, Instant createdAt, Instant updatedAt) {
}
