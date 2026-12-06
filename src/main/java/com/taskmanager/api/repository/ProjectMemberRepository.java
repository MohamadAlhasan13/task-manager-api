package com.taskmanager.api.repository;

import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.ProjectMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMemberId> {
}
