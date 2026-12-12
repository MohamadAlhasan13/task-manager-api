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
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.Hibernate;

/** A comment on a task (spec FR-10). Its author can edit or delete it (D-48). Deleted together with its task. */
@Entity
@Table(name = "comments")
public class Comment {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "task_id", nullable = false, updatable = false)
	private Task task;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "author_id", nullable = false, updatable = false)
	private User author;

	@Column(nullable = false, length = 2000)
	private String body;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** Null until the author first edits the comment (D-48). */
	@Column(name = "edited_at")
	private Instant editedAt;

	/** Optimistic locking (D-43): Hibernate increases it on every update and refuses stale writes. */
	@Version
	@Column(nullable = false)
	private long version;

	protected Comment() {
	}

	public Comment(Task task, User author, String body) {
		this.task = task;
		this.author = author;
		this.body = body;
	}

	@PrePersist
	void onCreate() {
		if (createdAt == null) {
			createdAt = DbTime.now();
		}
	}

	public UUID getId() {
		return id;
	}

	public Task getTask() {
		return task;
	}

	public User getAuthor() {
		return author;
	}

	public String getBody() {
		return body;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getEditedAt() {
		return editedAt;
	}

	public long getVersion() {
		return version;
	}

	/** Replaces the text and records when it was edited. */
	public void edit(String newBody) {
		this.body = newBody;
		this.editedAt = DbTime.now();
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o != null && Hibernate.getClass(this) == Hibernate.getClass(o)
				&& id != null && id.equals(((Comment) o).getId()));
	}

	@Override
	public int hashCode() {
		return Comment.class.hashCode();
	}

	@Override
	public String toString() {
		return "Comment[id=" + id + "]";
	}

}
