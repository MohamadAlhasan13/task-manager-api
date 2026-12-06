package com.taskmanager.api.service;

import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.mapper.UserMapper;
import com.taskmanager.api.repository.UserRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in user's profile (spec FR-03). */
@Service
public class UserService {

	private final UserRepository users;

	private final UserMapper userMapper;

	public UserService(UserRepository users, UserMapper userMapper) {
		this.users = users;
		this.userMapper = userMapper;
	}

	/** A valid token for a user that no longer exists is treated as not signed in (401). */
	@Transactional(readOnly = true)
	public UserResponse get(UUID userId) {
		return users.findById(userId)
				.map(userMapper::toResponse)
				.orElseThrow(() -> new UnauthorizedException("Authentication required"));
	}

}
