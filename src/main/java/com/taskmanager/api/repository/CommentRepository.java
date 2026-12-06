package com.taskmanager.api.repository;

import com.taskmanager.api.entity.Comment;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CommentRepository extends JpaRepository<Comment, UUID> {

	/** A task's comments, oldest first, with their authors in the same query. Ties are ordered by id. */
	@Query("""
			select c from Comment c
			join fetch c.author
			where c.task.id = :taskId
			order by c.createdAt, c.id
			""")
	List<Comment> findAllWithAuthorByTaskId(UUID taskId);

}
