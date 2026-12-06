package com.taskmanager.api.service;

import com.taskmanager.api.dto.AddMemberRequest;
import com.taskmanager.api.dto.MemberResponse;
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
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Project membership (spec FR-05). Authorization goes through {@link ProjectAccess}. */
@Service
public class MemberService {

	static final String NO_SUCH_USER = "No user with this email";

	static final String ALREADY_MEMBER = "User is already a member of this project";

	static final String OWNER_CANNOT_LEAVE = "The project owner can't be removed";

	static final String MEMBER_NOT_FOUND = "Member not found";

	private final ProjectMemberRepository members;

	private final UserRepository users;

	private final TaskRepository tasks;

	private final ProjectAccess access;

	private final MemberMapper mapper;

	private final Clock clock;

	public MemberService(ProjectMemberRepository members, UserRepository users, TaskRepository tasks,
			ProjectAccess access, MemberMapper mapper, Clock clock) {
		this.members = members;
		this.users = users;
		this.tasks = tasks;
		this.access = access;
		this.mapper = mapper;
		this.clock = clock;
	}

	/** Owner first, then by name. */
	@Transactional(readOnly = true)
	public List<MemberResponse> list(UUID projectId, UUID userId) {
		UUID ownerId = access.requireMember(projectId, userId).project().getOwner().getId();
		return members.findAllWithUserByProjectId(projectId).stream()
				.map(member -> mapper.toResponse(member, ownerId))
				.sorted(Comparator.comparing((MemberResponse m) -> !m.owner())
						.thenComparing(MemberResponse::name, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(MemberResponse::email))
				.toList();
	}

	@Transactional
	public MemberResponse add(UUID projectId, UUID userId, AddMemberRequest request) {
		ProjectAccess.Access a = access.requireOwnerToChange(projectId, userId);
		User newMember = users.findByEmail(request.email()).orElseThrow(() -> new NotFoundException(NO_SUCH_USER));
		if (members.existsById(new ProjectMemberId(projectId, newMember.getId()))) {
			throw new ConflictException(ALREADY_MEMBER);
		}
		try {
			ProjectMember saved = members.saveAndFlush(new ProjectMember(a.project(), newMember));
			return mapper.toResponse(saved, a.project().getOwner().getId());
		}
		catch (DataIntegrityViolationException ex) {
			// Added twice at the same moment: the primary key decides.
			if (String.valueOf(ex.getMessage()).contains("pk_project_members")) {
				throw new ConflictException(ALREADY_MEMBER);
			}
			throw ex;
		}
	}

	/**
	 * Removes a member and, in the same transaction, unassigns all their tasks in this project
	 * (spec FR-05). The owner can't be removed.
	 */
	@Transactional
	public void remove(UUID projectId, UUID userId, UUID memberUserId) {
		ProjectAccess.Access a = access.requireOwnerToChange(projectId, userId);
		if (a.project().getOwner().getId().equals(memberUserId)) {
			throw new ConflictException(OWNER_CANNOT_LEAVE);
		}
		ProjectMemberId id = new ProjectMemberId(projectId, memberUserId);
		if (!members.existsById(id)) {
			throw new NotFoundException(MEMBER_NOT_FOUND);
		}
		tasks.unassignAllInProject(projectId, memberUserId, clock.instant());
		members.deleteById(id);
		members.flush();
	}

}
