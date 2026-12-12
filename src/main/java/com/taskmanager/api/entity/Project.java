package com.taskmanager.api.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.Hibernate;

/** A project (spec FR-04). Archived projects stay readable but can't be modified until restored (D-47). */
@Entity
@Table(name = "projects")
public class Project {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "owner_id", nullable = false)
	private User owner;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(length = 2000)
	private String description;

	@Column(nullable = false)
	private boolean archived;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	/** Optimistic locking (D-43): Hibernate increases it on every update and refuses stale writes. */
	@Version
	@Column(nullable = false)
	private long version;

	protected Project() {
	}

	public Project(User owner, String name, String description) {
		this.owner = owner;
		this.name = name;
		this.description = description;
	}

	@PrePersist
	void onCreate() {
		Instant now = DbTime.now();
		if (createdAt == null) {
			createdAt = now;
		}
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = DbTime.now();
	}

	public UUID getId() {
		return id;
	}

	public User getOwner() {
		return owner;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public boolean isArchived() {
		return archived;
	}

	public void setArchived(boolean archived) {
		this.archived = archived;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o != null && Hibernate.getClass(this) == Hibernate.getClass(o)
				&& id != null && id.equals(((Project) o).getId()));
	}

	@Override
	public int hashCode() {
		return Project.class.hashCode();
	}

	@Override
	public String toString() {
		return "Project[id=" + id + "]";
	}

	public long getVersion() {
		return version;
	}

}
