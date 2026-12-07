package com.taskmanager.api.mapper;

import com.taskmanager.api.dto.MemberResponse;
import com.taskmanager.api.entity.ProjectMember;
import com.taskmanager.api.entity.User;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class MemberMapper {

	public MemberResponse toResponse(ProjectMember member, UUID ownerId) {
		User user = member.getUser();
		return new MemberResponse(user.getId(), user.getName(), user.getEmail(), user.getId().equals(ownerId),
				member.getJoinedAt());
	}

}
