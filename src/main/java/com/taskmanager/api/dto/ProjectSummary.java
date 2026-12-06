package com.taskmanager.api.dto;

import java.util.UUID;

/** One entry of {@code GET /api/projects}. */
public record ProjectSummary(UUID id, String name, boolean archived, ProjectRole myRole, long memberCount) {
}
