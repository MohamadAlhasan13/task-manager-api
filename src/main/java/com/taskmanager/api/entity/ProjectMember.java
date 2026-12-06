package com.taskmanager.api.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.Hibernate;

/**
 * Membership of a user in a project (spec FR-05). The owner has a row too; ownership itself
 * comes from {@link Project#getOwner()}.
 */
@Entity
@Table(name = "project_members")
public class ProjectMember {

	@EmbeddedId
	private ProjectMemberId id;

	@MapsId("projectId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "project_id", nullable = false)
	private Project project;

	@MapsId("userId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "joined_at", nullable = false, updatable = false)
	private Instant joinedAt;

	protected ProjectMember() {
	}

	public ProjectMember(Project project, User user) {
		this.id = new ProjectMemberId(project.getId(), user.getId());
		this.project = project;
		this.user = user;
	}

	@PrePersist
	void onCreate() {
		if (joinedAt == null) {
			joinedAt = DbTime.now();
		}
	}

	public ProjectMemberId getId() {
		return id;
	}

	public Project getProject() {
		return project;
	}

	public User getUser() {
		return user;
	}

	public Instant getJoinedAt() {
		return joinedAt;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o != null && Hibernate.getClass(this) == Hibernate.getClass(o)
				&& id != null && id.equals(((ProjectMember) o).getId()));
	}

	@Override
	public int hashCode() {
		return ProjectMember.class.hashCode();
	}

	@Override
	public String toString() {
		return "ProjectMember[" + id + "]";
	}

}
