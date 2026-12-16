package com.taskmanager.api.service;

import com.taskmanager.api.dto.CreateProjectRequest;
import com.taskmanager.api.dto.ProjectResponse;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.dto.ProjectSummary;
import com.taskmanager.api.dto.Texts;
import com.taskmanager.api.dto.UpdateProjectRequest;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.mapper.ProjectMapper;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.ProjectRepository;
import com.taskmanager.api.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Projects (spec FR-04). Authorization goes through {@link ProjectAccess}. */
@Service
public class ProjectService {

	static final String ALREADY_ARCHIVED = "Project is already archived";

	static final String NOT_ARCHIVED = "Project is not archived";

	static final String PROJECT_CHANGED = "This project was changed by someone else. Reload it and try again.";

	private final ProjectRepository projects;

	private final ProjectMemberRepository members;

	private final UserRepository users;

	private final ProjectAccess access;

	private final ProjectMapper mapper;

	public ProjectService(ProjectRepository projects, ProjectMemberRepository members, UserRepository users,
			ProjectAccess access, ProjectMapper mapper) {
		this.projects = projects;
		this.members = members;
		this.users = users;
		this.access = access;
		this.mapper = mapper;
	}

	/** The creator becomes the owner and gets a membership row, in the same transaction. */
	@Transactional
	public ProjectResponse create(UUID userId, CreateProjectRequest request) {
		User owner = users.findById(userId).orElseThrow(() -> new UnauthorizedException("Authentication required"));
		Project project = projects.save(new Project(owner, request.name(), request.description()));
		members.save(new ProjectMember(project, owner));
		projects.flush();
		return mapper.toResponse(project, ProjectRole.OWNER);
	}

	/** Only projects the user is a member of. {@code archived} null means both. */
	@Transactional(readOnly = true)
	public List<ProjectSummary> list(UUID userId, Boolean archived) {
		List<Boolean> states = archived == null ? List.of(false, true) : List.of(archived);
		return projects.findListRowsForUser(userId, states).stream()
				.map(row -> mapper.toSummary(row, userId))
				.toList();
	}

	@Transactional(readOnly = true)
	public ProjectResponse get(UUID projectId, UUID userId) {
		ProjectAccess.Access a = access.requireMember(projectId, userId);
		return mapper.toResponse(a.project(), a.role());
	}

	/** Changes only the fields present; {@code description: ""} removes the description. */
	@Transactional
	public ProjectResponse update(UUID projectId, UUID userId, UpdateProjectRequest request) {
		ProjectAccess.Access a = access.requireOwnerToChange(projectId, userId);
		Project project = a.project();
		if (request.version() != project.getVersion()) { // required by the request validation, D-44
			throw new ConflictException(PROJECT_CHANGED); // optimistic locking, D-43
		}
		if (request.name() != null) {
			project.setName(request.name());
		}
		if (request.description() != null) {
			project.setDescription(Texts.blankToNull(request.description()));
		}
		projects.flush();
		return mapper.toResponse(project, a.role());
	}

	/** Archived projects stay readable but can't be changed until the owner restores them (business rules). */
	@Transactional
	public ProjectResponse archive(UUID projectId, UUID userId) {
		ProjectAccess.Access a = access.requireOwnerToChange(projectId, userId, ALREADY_ARCHIVED);
		a.project().setArchived(true);
		projects.flush();
		return mapper.toResponse(a.project(), a.role());
	}

	/**
	 * Restores an archived project so it can be changed again (decision D-47). Same order of checks as
	 * {@link #archive}: 404 for outsiders, 409 if it isn't archived, then 403 for members.
	 */
	@Transactional
	public ProjectResponse unarchive(UUID projectId, UUID userId) {
		ProjectAccess.Access a = access.requireMember(projectId, userId);
		if (!a.project().isArchived()) {
			throw new ConflictException(NOT_ARCHIVED);
		}
		a.requireOwner();
		a.project().setArchived(false);
		projects.flush();
		return mapper.toResponse(a.project(), a.role());
	}

}
