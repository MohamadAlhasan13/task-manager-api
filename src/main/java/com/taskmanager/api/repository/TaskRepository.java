package com.taskmanager.api.repository;

import com.taskmanager.api.entity.Task;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TaskRepository extends JpaRepository<Task, UUID> {

	/**
	 * Unassigns every task of the user in the project in one statement (member removal, FR-05).
	 * Bulk updates skip {@code @PreUpdate}, so {@code updatedAt} is set here.
	 *
	 * @return the number of tasks that were unassigned
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Task t set t.assignee = null, t.updatedAt = :now
			where t.project.id = :projectId and t.assignee.id = :userId
			""")
	int unassignAllInProject(UUID projectId, UUID userId, Instant now);

}
