package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

/** A user as returned by the API. Never contains the password hash (spec FR-03). */
public record UserResponse(UUID id, String name, String email, Instant createdAt) {
}
