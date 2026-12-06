package com.taskmanager.api.controller;

import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

	private final UserService userService;

	private final CurrentUser currentUser;

	public UserController(UserService userService, CurrentUser currentUser) {
		this.userService = userService;
		this.currentUser = currentUser;
	}

	@GetMapping("/me")
	public UserResponse me() {
		return userService.get(currentUser.id());
	}

}
