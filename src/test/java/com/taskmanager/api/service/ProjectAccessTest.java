package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMemberId;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.ProjectRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The authorization rules and their order: 404, then 409 (archived), then 403. */
class ProjectAccessTest {

	private final ProjectRepository projects = mock(ProjectRepository.class);

	private final ProjectMemberRepository members = mock(ProjectMemberRepository.class);

	private final ProjectAccess access = new ProjectAccess(projects, members);

	private final User owner = user();

	private final User member = user();

	private final User outsider = user();

	private final Project project = new Project(owner, "Website", null);

	private final UUID projectId = UUID.randomUUID();

	ProjectAccessTest() {
		ReflectionTestUtils.setField(project, "id", projectId);
		when(projects.findWithOwnerById(projectId)).thenReturn(Optional.of(project));
		when(members.existsById(new ProjectMemberId(projectId, owner.getId()))).thenReturn(true);
		when(members.existsById(new ProjectMemberId(projectId, member.getId()))).thenReturn(true);
	}

	private static User user() {
		User user = new User("U", UUID.randomUUID() + "@example.com", "hash");
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	@Test
	void membersAndOwnersCanReadWithTheirRole() {
		assertThat(access.requireMember(projectId, owner.getId()).role()).isEqualTo(ProjectRole.OWNER);
		assertThat(access.requireMember(projectId, member.getId()).role()).isEqualTo(ProjectRole.MEMBER);
		assertThat(access.requireMember(projectId, member.getId()).project()).isSameAs(project);
	}

	@Test
	void outsidersAndMissingProjectsGetTheSame404() {
		assertThatThrownBy(() -> access.requireMember(projectId, outsider.getId()))
				.isInstanceOf(NotFoundException.class).hasMessageContaining("Project not found");
		assertThatThrownBy(() -> access.requireMember(UUID.randomUUID(), owner.getId()))
				.isInstanceOf(NotFoundException.class).hasMessageContaining("Project not found");
		// An outsider gets 404 even for owner-only changes on an archived project.
		project.setArchived(true);
		assertThatThrownBy(() -> access.requireOwnerToChange(projectId, outsider.getId()))
				.isInstanceOf(NotFoundException.class);
	}

	@Test
	void ownerOnlyChangesAre403ForMembers() {
		assertThat(access.requireOwnerToChange(projectId, owner.getId()).isOwner()).isTrue();
		assertThatThrownBy(() -> access.requireOwnerToChange(projectId, member.getId()))
				.isInstanceOf(ForbiddenException.class).hasMessageContaining("Only the project owner");
		assertThat(access.requireMemberToChange(projectId, member.getId()).isOwner()).isFalse();
	}

	@Test
	void changesToAnArchivedProjectAre409BeforeTheRoleCheck() {
		project.setArchived(true);

		assertThatThrownBy(() -> access.requireOwnerToChange(projectId, owner.getId()))
				.isInstanceOf(ConflictException.class).hasMessageContaining("archived");
		assertThatThrownBy(() -> access.requireOwnerToChange(projectId, member.getId()))
				.isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> access.requireMemberToChange(projectId, member.getId()))
				.isInstanceOf(ConflictException.class);
		assertThatThrownBy(() -> access.requireOwnerToChange(projectId, owner.getId(), "custom message"))
				.hasMessageContaining("custom message");
		// Reads still work.
		assertThat(access.requireMember(projectId, member.getId()).project().isArchived()).isTrue();
	}

}
