package com.taskmanager.api.service;

import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMemberId;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.ProjectRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The project authorization rules (architecture doc, "Authorization model"), in this order:
 * <ol>
 * <li>Project missing, or the user isn't a member: <b>404</b>, so outsiders can't tell the two apart.</li>
 * <li>The request changes an archived project: <b>409</b>.</li>
 * <li>An owner-only action by a member: <b>403</b>.</li>
 * </ol>
 * Every project, member, task and comment operation goes through here. Callers must run inside
 * a transaction (the returned project is a managed entity).
 */
@Component
public class ProjectAccess {

	static final String PROJECT_NOT_FOUND = "Project not found";

	static final String PROJECT_ARCHIVED = "Project is archived and can't be changed";

	static final String OWNER_ONLY = "Only the project owner can do this";

	private final ProjectRepository projects;

	private final ProjectMemberRepository members;

	public ProjectAccess(ProjectRepository projects, ProjectMemberRepository members) {
		this.projects = projects;
		this.members = members;
	}

	/** For reads: any member (owner included). */
	public Access requireMember(UUID projectId, UUID userId) {
		Project project = projects.findWithOwnerById(projectId)
				.orElseThrow(() -> new NotFoundException(PROJECT_NOT_FOUND));
		if (!members.existsById(new ProjectMemberId(projectId, userId))) {
			throw new NotFoundException(PROJECT_NOT_FOUND);
		}
		ProjectRole role = project.getOwner().getId().equals(userId) ? ProjectRole.OWNER : ProjectRole.MEMBER;
		return new Access(project, role);
	}

	/**
	 * For a project that is already loaded, for example through a task. A non-member gets 404 with
	 * {@code notFoundMessage} (such as "Task not found"), so a task's existence isn't revealed either.
	 */
	public Access requireMember(Project project, UUID userId, String notFoundMessage) {
		if (!members.existsById(new ProjectMemberId(project.getId(), userId))) {
			throw new NotFoundException(notFoundMessage);
		}
		ProjectRole role = project.getOwner().getId().equals(userId) ? ProjectRole.OWNER : ProjectRole.MEMBER;
		return new Access(project, role);
	}

	/** For changes any member may make (task status, comments): member, and not archived. */
	public Access requireMemberToChange(UUID projectId, UUID userId) {
		return requireMemberToChange(projectId, userId, PROJECT_ARCHIVED);
	}

	/** For owner-only changes: member, not archived, then owner. */
	public Access requireOwnerToChange(UUID projectId, UUID userId) {
		return requireOwnerToChange(projectId, userId, PROJECT_ARCHIVED);
	}

	/** Same as {@link #requireOwnerToChange(UUID, UUID)} with a specific 409 message. */
	public Access requireOwnerToChange(UUID projectId, UUID userId, String archivedMessage) {
		Access access = requireMemberToChange(projectId, userId, archivedMessage);
		if (!access.isOwner()) {
			throw new ForbiddenException(OWNER_ONLY);
		}
		return access;
	}

	private Access requireMemberToChange(UUID projectId, UUID userId, String archivedMessage) {
		Access access = requireMember(projectId, userId);
		if (access.project().isArchived()) {
			throw new ConflictException(archivedMessage);
		}
		return access;
	}

	/** The project and the current user's role in it. */
	public record Access(Project project, ProjectRole role) {

		public boolean isOwner() {
			return role == ProjectRole.OWNER;
		}

		/** 409 if the project is archived; otherwise this access. */
		public Access requireNotArchived() {
			if (project.isArchived()) {
				throw new ConflictException(PROJECT_ARCHIVED);
			}
			return this;
		}

		/** 403 unless the user is the owner; otherwise this access. */
		public Access requireOwner() {
			if (!isOwner()) {
				throw new ForbiddenException(OWNER_ONLY);
			}
			return this;
		}

	}

}
