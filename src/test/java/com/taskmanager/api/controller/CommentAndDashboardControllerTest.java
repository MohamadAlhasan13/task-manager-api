package com.taskmanager.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.dto.CommentResponse;
import com.taskmanager.api.dto.CreateCommentRequest;
import com.taskmanager.api.dto.DashboardResponse;
import com.taskmanager.api.dto.UpdateCommentRequest;
import com.taskmanager.api.dto.UserSummary;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.service.CommentService;
import com.taskmanager.api.service.DashboardService;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Web layer of the comment and dashboard endpoints. */
@WebMvcTest({ CommentController.class, DashboardController.class })
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, CurrentUser.class })
class CommentAndDashboardControllerTest {

	private static final UUID ME = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID PROJECT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

	private static final UUID TASK_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

	private static final CommentResponse COMMENT = new CommentResponse(UUID.randomUUID(), "Looks good",
			new UserSummary(ME, "Alice", "alice@example.com"), Instant.parse("2026-12-06T10:00:00Z"), null, 0);

	private static final UUID COMMENT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CommentService commentService;

	@MockitoBean
	private DashboardService dashboardService;

	private static RequestPostProcessor signedIn() {
		return jwt().jwt(token -> token.subject(ME.toString()));
	}

	private String comments() {
		return "/api/tasks/" + TASK_ID + "/comments";
	}

	@Test
	void endpointsRequireAToken() throws Exception {
		mockMvc.perform(get(comments())).andExpect(status().isUnauthorized());
		mockMvc.perform(patch(comments() + "/" + COMMENT_ID).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\"x\",\"version\":0}")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete(comments() + "/" + COMMENT_ID)).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/dashboard")).andExpect(status().isUnauthorized());
	}

	@Test
	void addReturns201WithTheComment() throws Exception {
		when(commentService.add(eq(TASK_ID), eq(ME), any())).thenReturn(COMMENT);

		mockMvc.perform(post(comments()).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\"Looks good\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.body").value("Looks good"))
				.andExpect(jsonPath("$.author.name").value("Alice"))
				.andExpect(jsonPath("$.createdAt").value("2026-12-06T10:00:00Z"));
		verify(commentService).add(TASK_ID, ME, new CreateCommentRequest("Looks good"));
	}

	@Test
	void addValidatesTheBody() throws Exception {
		for (String body : new String[] { "{}", "{\"body\":\" \\t \"}", "{\"body\":\"" + "x".repeat(2001) + "\"}" }) {
			mockMvc.perform(post(comments()).with(signedIn()).contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.fieldErrors.body").exists());
		}
		verify(commentService, never()).add(any(), any(), any());
	}

	@Test
	void addOnAnArchivedProjectIs409() throws Exception {
		when(commentService.add(eq(TASK_ID), eq(ME), any()))
				.thenThrow(new ConflictException("Project is archived and can't be changed"));

		mockMvc.perform(post(comments()).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\"Hi\"}"))
				.andExpect(status().isConflict());
	}

	@Test
	void editReturnsTheEditedComment() throws Exception {
		CommentResponse edited = new CommentResponse(COMMENT_ID, "Better", COMMENT.author(), COMMENT.createdAt(),
				Instant.parse("2026-12-06T11:00:00Z"), 1);
		when(commentService.edit(eq(TASK_ID), eq(COMMENT_ID), eq(ME), any())).thenReturn(edited);

		mockMvc.perform(patch(comments() + "/" + COMMENT_ID).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\" Better \",\"version\":0}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.body").value("Better"))
				.andExpect(jsonPath("$.editedAt").value("2026-12-06T11:00:00Z"))
				.andExpect(jsonPath("$.version").value(1));
		verify(commentService).edit(TASK_ID, COMMENT_ID, ME, new UpdateCommentRequest("Better", 0L));
	}

	@Test
	void editNeedsABodyAndTheVersion() throws Exception {
		mockMvc.perform(patch(comments() + "/" + COMMENT_ID).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\"Better\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").value("must not be null"));
		mockMvc.perform(patch(comments() + "/" + COMMENT_ID).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\" \",\"version\":0}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.body").exists());
		verify(commentService, never()).edit(any(), any(), any(), any());
	}

	@Test
	void deleteReturns204AndKeepsTheAuthorOnlyError() throws Exception {
		mockMvc.perform(delete(comments() + "/" + COMMENT_ID).with(signedIn())).andExpect(status().isNoContent());
		verify(commentService).delete(TASK_ID, COMMENT_ID, ME);

		org.mockito.Mockito.doThrow(new ForbiddenException("Only the author can change this comment"))
				.when(commentService).delete(TASK_ID, COMMENT_ID, ME);
		mockMvc.perform(delete(comments() + "/" + COMMENT_ID).with(signedIn()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Only the author can change this comment"));
	}

	@Test
	void listReturnsAnArray() throws Exception {
		when(commentService.list(TASK_ID, ME)).thenReturn(List.of(COMMENT));

		mockMvc.perform(get(comments()).with(signedIn()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].body").value("Looks good"));
	}

	@Test
	void dashboardShowsCountsInStatusOrder() throws Exception {
		Map<TaskStatus, Long> counts = new EnumMap<>(TaskStatus.class);
		counts.put(TaskStatus.TODO, 4L);
		counts.put(TaskStatus.IN_PROGRESS, 0L);
		counts.put(TaskStatus.DONE, 7L);
		when(dashboardService.get(PROJECT_ID, ME))
				.thenReturn(new DashboardResponse(PROJECT_ID, counts, 0, List.of(), 0, List.of()));

		mockMvc.perform(get("/api/projects/" + PROJECT_ID + "/dashboard").with(signedIn()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()))
				.andExpect(jsonPath("$.statusCounts.TODO").value(4))
				.andExpect(jsonPath("$.statusCounts.IN_PROGRESS").value(0))
				.andExpect(jsonPath("$.statusCounts.DONE").value(7))
				.andExpect(jsonPath("$.overdueCount").value(0))
				.andExpect(jsonPath("$.overdueTasks").isArray())
				.andExpect(jsonPath("$.myTaskCount").value(0))
				.andExpect(jsonPath("$.myTasks").isArray());
	}

}
