package com.taskmanager.api.repository;

import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.ProjectMemberId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMemberId> {

	/** Members of a project with their user loaded (no query per member). */
	@Query("select m from ProjectMember m join fetch m.user where m.project.id = :projectId")
	List<ProjectMember> findAllWithUserByProjectId(UUID projectId);

}
