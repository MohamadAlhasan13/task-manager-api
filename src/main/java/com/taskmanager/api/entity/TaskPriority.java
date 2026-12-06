package com.taskmanager.api.entity;

/** Task priority (spec FR-08). Stored as text; must match the {@code ck_tasks_priority} CHECK. */
public enum TaskPriority {
	LOW,
	MEDIUM,
	HIGH
}
