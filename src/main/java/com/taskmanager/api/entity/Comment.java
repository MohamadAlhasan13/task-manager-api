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
import java.time.Instant;
import java.util.UUID;
import org.hibernate.Hibernate;

/** A comment on a task (spec FR-10). Deleted together with its task. */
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
