package com.taskmanager.api.repository;

import java.time.Instant;
import java.util.UUID;

/** One row of "my projects", read in a single query together with the member count. */
public record ProjectListRow(UUID id, String name, boolean archived, UUID ownerId, Instant createdAt,
		long memberCount) {
}
