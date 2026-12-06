package com.taskmanager.api.repository;

import com.taskmanager.api.entity.Project;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

	/** The project with its owner loaded, so mapping the owner doesn't need another query. */
	@Query("select p from Project p join fetch p.owner where p.id = :id")
	Optional<Project> findWithOwnerById(UUID id);

	/**
	 * Projects the user is a member of (owners have a membership row too), newest first, with
	 * their member counts, in one query. Pass {@code [false]}, {@code [true]} or both states.
	 */
	@Query("""
			select new com.taskmanager.api.repository.ProjectListRow(
				p.id, p.name, p.archived, p.owner.id, p.createdAt,
				(select count(all_m) from ProjectMember all_m where all_m.project = p))
			from ProjectMember m join m.project p
			where m.user.id = :userId and p.archived in :archivedStates
			order by p.createdAt desc, p.id
			""")
	List<ProjectListRow> findListRowsForUser(UUID userId, Collection<Boolean> archivedStates);

}
