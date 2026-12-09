package com.taskmanager.api.mapper;

import com.taskmanager.api.dto.ProjectResponse;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.dto.ProjectSummary;
import com.taskmanager.api.dto.UserSummary;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.repository.ProjectListRow;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ProjectMapper {

	public ProjectResponse toResponse(Project project, ProjectRole myRole) {
		return new ProjectResponse(project.getId(), project.getName(), project.getDescription(), project.isArchived(),
				toSummary(project.getOwner()), myRole, project.getCreatedAt(), project.getUpdatedAt(),
				project.getVersion());
	}

	public ProjectSummary toSummary(ProjectListRow row, UUID currentUserId) {
		ProjectRole role = row.ownerId().equals(currentUserId) ? ProjectRole.OWNER : ProjectRole.MEMBER;
		return new ProjectSummary(row.id(), row.name(), row.archived(), role, row.memberCount());
	}

	public UserSummary toSummary(User user) {
		return new UserSummary(user.getId(), user.getName(), user.getEmail());
	}

}
