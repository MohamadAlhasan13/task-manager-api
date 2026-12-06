package com.taskmanager.api.controller;

import com.taskmanager.api.dto.AddMemberRequest;
import com.taskmanager.api.dto.MemberResponse;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.MemberService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/members")
public class MemberController {

	private final MemberService memberService;

	private final CurrentUser currentUser;

	public MemberController(MemberService memberService, CurrentUser currentUser) {
		this.memberService = memberService;
		this.currentUser = currentUser;
	}

	@GetMapping
	public List<MemberResponse> list(@PathVariable UUID projectId) {
		return memberService.list(projectId, currentUser.id());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public MemberResponse add(@PathVariable UUID projectId, @Valid @RequestBody AddMemberRequest request) {
		return memberService.add(projectId, currentUser.id(), request);
	}

	/** Their tasks in this project become unassigned. */
	@DeleteMapping("/{userId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(@PathVariable UUID projectId, @PathVariable UUID userId) {
		memberService.remove(projectId, currentUser.id(), userId);
	}

}
