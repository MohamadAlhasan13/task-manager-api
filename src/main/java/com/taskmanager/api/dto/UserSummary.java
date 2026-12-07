package com.taskmanager.api.dto;

import java.util.UUID;

/** A user as shown inside other resources (project owner, task assignee, comment author). */
public record UserSummary(UUID id, String name, String email) {
}
