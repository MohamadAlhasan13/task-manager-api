package com.taskmanager.api.controller;

import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.dto.CreateCommentRequest;
import com.taskmanager.api.dto.UpdateCommentRequest;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.service.CommentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tasks/{taskId}/comments")
public class CommentController {

	private final CommentService commentService;

	private final CurrentUser currentUser;

	public CommentController(CommentService commentService, CurrentUser currentUser) {
		this.commentService = commentService;
		this.currentUser = currentUser;
	}

	@GetMapping
	public List<CommentResponse> list(@PathVariable UUID taskId) {
		return commentService.list(taskId, currentUser.id());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CommentResponse add(@PathVariable UUID taskId, @Valid @RequestBody CreateCommentRequest request) {
		return commentService.add(taskId, currentUser.id(), request);
	}

	@PatchMapping("/{commentId}")
	public CommentResponse edit(@PathVariable UUID taskId, @PathVariable UUID commentId,
			@Valid @RequestBody UpdateCommentRequest request) {
		return commentService.edit(taskId, commentId, currentUser.id(), request);
	}

	@DeleteMapping("/{commentId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID taskId, @PathVariable UUID commentId) {
		commentService.delete(taskId, commentId, currentUser.id());
	}

}
