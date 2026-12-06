package com.taskmanager.api.entity;

/** Task status (spec FR-07). Stored as text; must match the {@code ck_tasks_status} CHECK. */
public enum TaskStatus {
	TODO,
	IN_PROGRESS,
	DONE
}
