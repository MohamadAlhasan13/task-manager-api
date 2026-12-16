package com.taskmanager.api.mapper;

import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.entity.Comment;
import org.springframework.stereotype.Component;

@Component
public class CommentMapper {

	private final ProjectMapper projectMapper;

	public CommentMapper(ProjectMapper projectMapper) {
		this.projectMapper = projectMapper;
	}

	public CommentResponse toResponse(Comment comment) {
		return new CommentResponse(comment.getId(), comment.getBody(), projectMapper.toSummary(comment.getAuthor()),
				comment.getCreatedAt(), comment.getEditedAt(), comment.getVersion());
	}

}
