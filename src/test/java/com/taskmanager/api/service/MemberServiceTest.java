package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.AddMemberRequest;
import com.taskmanager.api.dto.MemberResponse;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.ProjectMemberId;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.mapper.MemberMapper;
import com.taskmanager.api.repository.ProjectMemberRepository;
import com.taskmanager.api.repository.TaskRepository;
import com.taskmanager.api.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class MemberServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-06T12:00:00Z");

	private final ProjectMemberRepository members = mock(ProjectMemberRepository.class);

	private final UserRepository users = mock(UserRepository.class);

	private final TaskRepository tasks = mock(TaskRepository.class);

	private final ProjectAccess access = mock(ProjectAccess.class);

	private final MemberService service = new MemberService(members, users, tasks, access, new MemberMapper(),
			Clock.fixed(NOW, ZoneOffset.UTC));

	private final User owner = user("Zed Owner");

	private final User bob = user("bob");

	private final User alice = user("Alice");

	private final Project project = new Project(owner, "Website", null);

	private final UUID projectId = UUID.randomUUID();

	MemberServiceTest() {
		ReflectionTestUtils.setField(project, "id", projectId);
		ProjectAccess.Access ownerAccess = new ProjectAccess.Access(project, ProjectRole.OWNER);
		when(access.requireMember(projectId, owner.getId())).thenReturn(ownerAccess);
		when(access.requireOwnerToChange(projectId, owner.getId())).thenReturn(ownerAccess);
	}

	private static User user(String name) {
		User user = new User(name, name.replace(" ", ".").toLowerCase() + "@example.com", "hash");
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
		return user;
	}

	@Test
	void listPutsTheOwnerFirstThenSortsByName() {
		when(members.findAllWithUserByProjectId(projectId)).thenReturn(List.of(
				new ProjectMember(project, bob), new ProjectMember(project, owner), new ProjectMember(project, alice)));

		List<MemberResponse> list = service.list(projectId, owner.getId());

		assertThat(list).extracting(MemberResponse::name).containsExactly("Zed Owner", "Alice", "bob");
		assertThat(list).extracting(MemberResponse::owner).containsExactly(true, false, false);
	}

	@Test
	void addFindsTheUserByNormalizedEmail() {
		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
		when(members.saveAndFlush(any(ProjectMember.class))).thenAnswer(call -> call.getArgument(0));

		MemberResponse added = service.add(projectId, owner.getId(), new AddMemberRequest(" ALICE@example.com "));

		assertThat(added.userId()).isEqualTo(alice.getId());
		assertThat(added.owner()).isFalse();
	}

	@Test
	void addRejectsUnknownEmailsAndExistingMembers() {
		when(users.findByEmail(anyString())).thenReturn(Optional.empty());
		assertThatThrownBy(() -> service.add(projectId, owner.getId(), new AddMemberRequest("nobody@example.com")))
				.isInstanceOf(NotFoundException.class).hasMessageContaining("No user with this email");

		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
		when(members.existsById(new ProjectMemberId(projectId, alice.getId()))).thenReturn(true);
		assertThatThrownBy(() -> service.add(projectId, owner.getId(), new AddMemberRequest("alice@example.com")))
				.isInstanceOf(ConflictException.class).hasMessageContaining("already a member");
		verify(members, never()).saveAndFlush(any());
	}

	@Test
	void addTurnsAPrimaryKeyRaceInto409() {
		when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
		when(members.saveAndFlush(any(ProjectMember.class)))
				.thenThrow(new DataIntegrityViolationException("violates \"pk_project_members\""));

		assertThatThrownBy(() -> service.add(projectId, owner.getId(), new AddMemberRequest("alice@example.com")))
				.isInstanceOf(ConflictException.class);
	}

	@Test
	void removeUnassignsTheirTasksThenDeletesTheMembership() {
		ProjectMemberId id = new ProjectMemberId(projectId, bob.getId());
		when(members.existsById(id)).thenReturn(true);

		service.remove(projectId, owner.getId(), bob.getId());

		InOrder order = inOrder(tasks, members);
		order.verify(tasks).unassignAllInProject(projectId, bob.getId(), NOW);
		order.verify(members).deleteById(id);
	}

	@Test
	void theOwnerCantBeRemovedAndUnknownMembersAre404() {
		assertThatThrownBy(() -> service.remove(projectId, owner.getId(), owner.getId()))
				.isInstanceOf(ConflictException.class).hasMessageContaining("owner can't be removed");

		assertThatThrownBy(() -> service.remove(projectId, owner.getId(), UUID.randomUUID()))
				.isInstanceOf(NotFoundException.class).hasMessageContaining("Member not found");

		verify(tasks, never()).unassignAllInProject(any(), any(), any());
		verify(members, never()).deleteById(any());
	}

}
