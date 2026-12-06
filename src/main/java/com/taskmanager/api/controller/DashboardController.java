package com.taskmanager.api.controller;

import com.taskmanager.api.dto.DashboardResponse;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.DashboardService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

	private final DashboardService dashboardService;

	private final CurrentUser currentUser;

	public DashboardController(DashboardService dashboardService, CurrentUser currentUser) {
		this.dashboardService = dashboardService;
		this.currentUser = currentUser;
	}

	@GetMapping("/api/projects/{projectId}/dashboard")
	public DashboardResponse get(@PathVariable UUID projectId) {
		return dashboardService.get(projectId, currentUser.id());
	}

}
