package com.taskmanager.api.dto;

/** The current user's role in a project. Ownership comes from {@code projects.owner_id}. */
public enum ProjectRole {
	OWNER,
	MEMBER
}
