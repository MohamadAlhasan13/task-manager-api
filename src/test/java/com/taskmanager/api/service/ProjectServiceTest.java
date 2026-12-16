package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.CreateProjectRequest;
import com.taskmanager.api.dto.ProjectResponse;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.dto.ProjectSummary;
import com.taskmanager.api.dto.UpdateProjectRequest;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.mapper.ProjectMapper;
import com.taskmanager.api.repository.ProjectListRow;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.ProjectRepository;
import com.taskmanager.api.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class ProjectServiceTest {

	private final ProjectRepository projects = mock(ProjectRepository.class);

	private final ProjectMemberRepository members = mock(ProjectMemberRepository.class);

	private final UserRepository users = mock(UserRepository.class);

	private final ProjectAccess access = mock(ProjectAccess.class);

	private final ProjectService service = new ProjectService(projects, members, users, access, new ProjectMapper());

	private final User owner = user("Owner");

	private static User user(String name) {
		User user = new User(name, name.toLowerCase() + "@example.com", "hash");
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	private Project project(boolean archived) {
		Project project = new Project(owner, "Website", "Old description");
		ReflectionTestUtils.setField(project, "id", UUID.randomUUID());
		project.setArchived(archived);
		return project;
	}

	@Test
	void createMakesTheCreatorOwnerAndMember() {
		when(users.findById(owner.getId())).thenReturn(Optional.of(owner));
		when(projects.save(any(Project.class))).thenAnswer(call -> {
			Project p = call.getArgument(0);
			ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
			return p;
		});

		ProjectResponse response = service.create(owner.getId(), new CreateProjectRequest(" Website ", "  "));

		ArgumentCaptor<ProjectMember> membership = ArgumentCaptor.forClass(ProjectMember.class);
		InOrder order = inOrder(projects, members);
		order.verify(projects).save(any(Project.class));
		order.verify(members).save(membership.capture());
		assertThat(membership.getValue().getUser()).isSameAs(owner);
		assertThat(membership.getValue().getId().getProjectId()).isEqualTo(response.id());
		assertThat(response.name()).isEqualTo("Website");
		assertThat(response.description()).isNull();
		assertThat(response.myRole()).isEqualTo(ProjectRole.OWNER);
		assertThat(response.owner().id()).isEqualTo(owner.getId());
		assertThat(response.archived()).isFalse();
	}

	@Test
	void listMapsRolesAndPassesTheArchivedFilter() {
		UUID me = owner.getId();
		ProjectListRow mine = new ProjectListRow(UUID.randomUUID(), "Mine", false, me, Instant.now(), 3);
		ProjectListRow theirs = new ProjectListRow(UUID.randomUUID(), "Theirs", true, UUID.randomUUID(),
				Instant.now(), 2);
		when(projects.findListRowsForUser(me, List.of(false, true))).thenReturn(List.of(mine, theirs));
		when(projects.findListRowsForUser(me, List.of(true))).thenReturn(List.of(theirs));

		List<ProjectSummary> all = service.list(me, null);
		List<ProjectSummary> archivedOnly = service.list(me, true);

		assertThat(all).extracting(ProjectSummary::myRole).containsExactly(ProjectRole.OWNER, ProjectRole.MEMBER);
		assertThat(all).extracting(ProjectSummary::memberCount).containsExactly(3L, 2L);
		assertThat(archivedOnly).extracting(ProjectSummary::name).containsExactly("Theirs");
	}

	@Test
	void updateChangesOnlyTheFieldsPresent() {
		Project project = project(false);
		when(access.requireOwnerToChange(project.getId(), owner.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));

		service.update(project.getId(), owner.getId(), new UpdateProjectRequest("New name", null, 0L));
		assertThat(project.getName()).isEqualTo("New name");
		assertThat(project.getDescription()).isEqualTo("Old description");

		service.update(project.getId(), owner.getId(), new UpdateProjectRequest(null, "  New description ", 0L));
		assertThat(project.getName()).isEqualTo("New name");
		assertThat(project.getDescription()).isEqualTo("New description");

		service.update(project.getId(), owner.getId(), new UpdateProjectRequest(null, "", 0L));
		assertThat(project.getDescription()).isNull();
	}

	@Test
	void updateWithAStaleVersionIs409AndChangesNothing() {
		Project project = project(false);
		ReflectionTestUtils.setField(project, "version", 2L);
		when(access.requireOwnerToChange(project.getId(), owner.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));

		assertThatThrownBy(() -> service.update(project.getId(), owner.getId(),
				new UpdateProjectRequest("Old view", null, 1L)))
				.isInstanceOf(ConflictException.class).hasMessageContaining(ProjectService.PROJECT_CHANGED);
		assertThat(project.getName()).isEqualTo("Website");
		verify(projects, never()).flush();

		service.update(project.getId(), owner.getId(), new UpdateProjectRequest("Current view", null, 2L));
		assertThat(project.getName()).isEqualTo("Current view");
	}

	@Test
	void updateIsRefusedWhenAccessIsRefused() {
		UUID projectId = UUID.randomUUID();
		when(access.requireOwnerToChange(any(), any())).thenThrow(new ForbiddenException("Only the project owner"));

		assertThatThrownBy(() -> service.update(projectId, owner.getId(), new UpdateProjectRequest("X", null, 0L)))
				.isInstanceOf(ForbiddenException.class);
		verify(projects, never()).flush();
	}

	@Test
	void archiveSetsTheFlagAndUsesTheAlreadyArchivedMessage() {
		Project project = project(false);
		when(access.requireOwnerToChange(project.getId(), owner.getId(), ProjectService.ALREADY_ARCHIVED))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));

		ProjectResponse response = service.archive(project.getId(), owner.getId());

		assertThat(project.isArchived()).isTrue();
		assertThat(response.archived()).isTrue();

		when(access.requireOwnerToChange(project.getId(), owner.getId(), ProjectService.ALREADY_ARCHIVED))
				.thenThrow(new ConflictException(ProjectService.ALREADY_ARCHIVED));
		assertThatThrownBy(() -> service.archive(project.getId(), owner.getId()))
				.isInstanceOf(ConflictException.class).hasMessageContaining("already archived");
	}

	@Test
	void unarchiveClearsTheFlagForTheOwner() {
		Project project = project(true);
		when(access.requireMember(project.getId(), owner.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.OWNER));

		ProjectResponse response = service.unarchive(project.getId(), owner.getId());

		assertThat(project.isArchived()).isFalse();
		assertThat(response.archived()).isFalse();
		verify(projects).flush();
	}

	@Test
	void unarchiveRefusesAProjectThatIsNotArchivedBeforeCheckingTheRole() {
		Project project = project(false);
		User member = user("Member");
		when(access.requireMember(project.getId(), member.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.MEMBER));

		assertThatThrownBy(() -> service.unarchive(project.getId(), member.getId()))
				.isInstanceOf(ConflictException.class).hasMessageContaining(ProjectService.NOT_ARCHIVED);
		verify(projects, never()).flush();
	}

	@Test
	void unarchiveIsOwnerOnly() {
		Project project = project(true);
		User member = user("Member");
		when(access.requireMember(project.getId(), member.getId()))
				.thenReturn(new ProjectAccess.Access(project, ProjectRole.MEMBER));

		assertThatThrownBy(() -> service.unarchive(project.getId(), member.getId()))
				.isInstanceOf(ForbiddenException.class);
		assertThat(project.isArchived()).isTrue();
		verify(projects, never()).flush();
	}

}
