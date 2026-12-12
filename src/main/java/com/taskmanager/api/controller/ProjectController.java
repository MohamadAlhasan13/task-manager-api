package com.taskmanager.api.controller;

import com.taskmanager.api.dto.CreateProjectRequest;
import com.taskmanager.api.dto.ProjectResponse;
import com.taskmanager.api.dto.ProjectSummary;
import com.taskmanager.api.dto.UpdateProjectRequest;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.ProjectService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

	private final ProjectService projectService;

	private final CurrentUser currentUser;

	public ProjectController(ProjectService projectService, CurrentUser currentUser) {
		this.projectService = projectService;
		this.currentUser = currentUser;
	}

	@GetMapping
	public List<ProjectSummary> list(@RequestParam(required = false) Boolean archived) {
		return projectService.list(currentUser.id(), archived);
	}

	@PostMapping
	public ResponseEntity<ProjectResponse> create(@Valid @RequestBody CreateProjectRequest request) {
		ProjectResponse created = projectService.create(currentUser.id(), request);
		return ResponseEntity.created(URI.create("/api/projects/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	public ProjectResponse get(@PathVariable UUID id) {
		return projectService.get(id, currentUser.id());
	}

	@PatchMapping("/{id}")
	public ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateProjectRequest request) {
		return projectService.update(id, currentUser.id(), request);
	}

	@PostMapping("/{id}/archive")
	public ProjectResponse archive(@PathVariable UUID id) {
		return projectService.archive(id, currentUser.id());
	}

	@PostMapping("/{id}/unarchive")
	public ProjectResponse unarchive(@PathVariable UUID id) {
		return projectService.unarchive(id, currentUser.id());
	}

}
