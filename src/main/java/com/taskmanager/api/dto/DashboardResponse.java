package com.taskmanager.api.dto;

import com.taskmanager.api.entity.TaskStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Project dashboard (spec FR-11). {@code statusCounts} has every status, 0 included.
 * The two lists hold at most {@code DashboardService.LIST_LIMIT} tasks; {@code overdueCount} and
 * {@code myTaskCount} are the full totals (decision D-32).
 *
 * @param overdueTasks due before today (UTC) and not DONE, oldest due date first
 * @param myTasks assigned to the current user and not DONE, soonest due date first, no due date last
 */
public record DashboardResponse(UUID projectId, Map<TaskStatus, Long> statusCounts, long overdueCount,
		List<TaskResponse> overdueTasks, long myTaskCount, List<TaskResponse> myTasks) {
}
