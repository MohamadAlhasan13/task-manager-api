package com.taskmanager.api.dto;

import java.time.Instant;
import java.util.UUID;

/** A project member. {@code owner} is true for the project's owner. */
public record MemberResponse(UUID userId, String name, String email, boolean owner, Instant joinedAt) {
}
