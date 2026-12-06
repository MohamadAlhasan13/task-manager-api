package com.taskmanager.api.repository;

import com.taskmanager.api.entity.Task;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TaskRepository extends JpaRepository<Task, UUID>, JpaSpecificationExecutor<Task> {

	/** The task with its project, the project owner and the assignee, in one query. */
	@Query("""
			select t from Task t
			join fetch t.project p
			join fetch p.owner
			left join fetch t.assignee
			where t.id = :id
			""")
	Optional<Task> findWithDetailsById(UUID id);

	/** The task list (FR-09). Loads each task's assignee in the same query, so no N+1 queries. */
	@Override
	@EntityGraph(attributePaths = "assignee")
	Page<Task> findAll(Specification<Task> spec, Pageable pageable);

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
