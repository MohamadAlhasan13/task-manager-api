package com.taskmanager.api.repository;

import com.taskmanager.api.entity.TaskStatus;

/** Number of tasks with one status in a project (dashboard). */
public record StatusCount(TaskStatus status, long count) {
}
