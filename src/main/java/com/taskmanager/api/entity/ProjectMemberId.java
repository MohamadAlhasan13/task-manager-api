package com.taskmanager.api.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of {@link ProjectMember}: (project_id, user_id). */
@Embeddable
public class ProjectMemberId implements Serializable {

	@Column(name = "project_id", nullable = false)
	private UUID projectId;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	protected ProjectMemberId() {
	}

	public ProjectMemberId(UUID projectId, UUID userId) {
		this.projectId = projectId;
		this.userId = userId;
	}

	public UUID getProjectId() {
		return projectId;
	}

	public UUID getUserId() {
		return userId;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof ProjectMemberId other
				&& Objects.equals(projectId, other.projectId) && Objects.equals(userId, other.userId));
	}

	@Override
	public int hashCode() {
		return Objects.hash(projectId, userId);
	}

	@Override
	public String toString() {
		return "ProjectMemberId[projectId=" + projectId + ", userId=" + userId + "]";
	}

}
