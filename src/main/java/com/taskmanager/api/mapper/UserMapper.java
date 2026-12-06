package com.taskmanager.api.mapper;

import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

	public UserResponse toResponse(User user) {
		return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getCreatedAt());
	}

}
