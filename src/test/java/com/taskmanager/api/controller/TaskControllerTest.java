package com.taskmanager.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.dto.CreateTaskRequest;
import com.taskmanager.api.dto.PageResponse;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.dto.UpdateTaskRequest;
import com.taskmanager.api.dto.UserSummary;
import com.taskmanager.api.entity.TaskPriority;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.repository.TaskFilter;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.service.TaskService;
import com.taskmanager.api.service.TaskService.TaskSort;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Web layer of the task endpoints: status codes, validation, query parameters and JSON shape. */
@WebMvcTest(TaskController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, CurrentUser.class })
class TaskControllerTest {

	private static final UUID ME = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID PROJECT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

	private static final UUID TASK_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

	private static final TaskResponse TASK = new TaskResponse(TASK_ID, PROJECT_ID, "Write docs", null, TaskStatus.TODO,
			TaskPriority.HIGH, LocalDate.of(2026, 12, 1), new UserSummary(ME, "Alice", "alice@example.com"), true,
			Instant.parse("2026-12-06T10:00:00Z"), Instant.parse("2026-12-06T11:00:00Z"), 3);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TaskService taskService;

	private static RequestPostProcessor signedIn() {
		return jwt().jwt(token -> token.subject(ME.toString()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.with(signedIn()).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private String tasks() {
		return "/api/projects/" + PROJECT_ID + "/tasks";
	}

	@Test
	void everyEndpointRequiresAToken() throws Exception {
		mockMvc.perform(get(tasks())).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/tasks/" + TASK_ID)).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/tasks/" + TASK_ID)).andExpect(status().isUnauthorized());
		verifyNoInteractions(taskService);
	}

	@Test
	void createReturns201WithLocationAndTheTask() throws Exception {
		when(taskService.create(eq(PROJECT_ID), eq(ME), any())).thenReturn(TASK);

		mockMvc.perform(json(post(tasks()),
				"{\"title\":\"Write docs\",\"priority\":\"HIGH\",\"dueDate\":\"2026-12-01\",\"assigneeId\":\"" + ME + "\"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/tasks/" + TASK_ID))
				.andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()))
				.andExpect(jsonPath("$.status").value("TODO"))
				.andExpect(jsonPath("$.dueDate").value("2026-12-01"))
				.andExpect(jsonPath("$.assignee.name").value("Alice"))
				.andExpect(jsonPath("$.overdue").value(true))
				.andExpect(jsonPath("$.version").value(3));

		ArgumentCaptor<CreateTaskRequest> sent = ArgumentCaptor.forClass(CreateTaskRequest.class);
		verify(taskService).create(eq(PROJECT_ID), eq(ME), sent.capture());
		assertThat(sent.getValue().priority()).isEqualTo(TaskPriority.HIGH);
	}

	@Test
	void createValidatesTheBody() throws Exception {
		mockMvc.perform(json(post(tasks()), "{\"title\":\"  \",\"description\":\"" + "x".repeat(5001) + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.title").exists())
				.andExpect(jsonPath("$.fieldErrors.description").exists());
		mockMvc.perform(json(post(tasks()), "{\"title\":\"x\",\"priority\":\"URGENT\"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(json(post(tasks()), "{\"title\":\"x\",\"dueDate\":\"06/12/2026\"}"))
				.andExpect(status().isBadRequest());
		verify(taskService, never()).create(any(), any(), any());
	}

	@Test
	void patchTellsALeftOutFieldFromAnExplicitNull() throws Exception {
		when(taskService.update(eq(TASK_ID), eq(ME), any())).thenReturn(TASK);

		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID), "{\"assigneeId\":null,\"title\":\" New \",\"version\":0}"))
				.andExpect(status().isOk());

		ArgumentCaptor<UpdateTaskRequest> sent = ArgumentCaptor.forClass(UpdateTaskRequest.class);
		verify(taskService).update(eq(TASK_ID), eq(ME), sent.capture());
		UpdateTaskRequest request = sent.getValue();
		assertThat(request.hasAssigneeId()).isTrue();
		assertThat(request.getAssigneeId()).isNull();
		assertThat(request.hasTitle()).isTrue();
		assertThat(request.getTitle()).isEqualTo("New");
		assertThat(request.hasDescription()).isFalse();
		assertThat(request.hasDueDate()).isFalse();
		assertThat(request.hasPriority()).isFalse();
	}

	@Test
	void patchRejectsABlankTitle() throws Exception {
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID), "{\"title\":\" \",\"version\":0}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.title").value("must not be blank"));
	}

	@Test
	void statusChangeNeedsAValidStatusAndPassesItOn() throws Exception {
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{}")).andExpect(status().isBadRequest());
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{\"status\":\"BLOCKED\",\"version\":0}"))
				.andExpect(status().isBadRequest());

		when(taskService.changeStatus(TASK_ID, ME, TaskStatus.DONE, 0L))
				.thenThrow(new ForbiddenException("Only the project owner or the assignee can change the status"));
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{\"status\":\"DONE\",\"version\":0}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Only the project owner or the assignee can change the status"));
	}

	@Test
	void statusChangePassesTheVersionOnAndRejectsANegativeOne() throws Exception {
		when(taskService.changeStatus(TASK_ID, ME, TaskStatus.DONE, 3L)).thenReturn(TASK);
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{\"status\":\"DONE\",\"version\":3}"))
				.andExpect(status().isOk());
		verify(taskService).changeStatus(TASK_ID, ME, TaskStatus.DONE, 3L);

		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{\"status\":\"DONE\",\"version\":-1}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").exists());
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID), "{\"title\":\"x\",\"version\":-1}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").exists());
	}

	@Test
	void bothTaskChangesNeedTheVersion() throws Exception {
		// D-44: leaving the version out would skip the conflict check, so it is a 400.
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID + "/status"), "{\"status\":\"DONE\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").value("must not be null"));
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID), "{\"title\":\"x\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").value("must not be null"));
		mockMvc.perform(json(patch("/api/tasks/" + TASK_ID), "{\"title\":\"x\",\"version\":null}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").value("must not be null"));
		verify(taskService, never()).update(any(), any(), any());
		verify(taskService, never()).changeStatus(any(), any(), any(), anyLong());
	}

	@Test
	void deleteReturns204() throws Exception {
		mockMvc.perform(delete("/api/tasks/" + TASK_ID).with(signedIn())).andExpect(status().isNoContent());
		verify(taskService).delete(TASK_ID, ME);
	}

	@Test
	void listPassesFiltersSortAndPaging() throws Exception {
		when(taskService.list(any(), any(), any(), any(), anyInt(), anyInt()))
				.thenReturn(new PageResponse<>(List.of(TASK), 1, 5, 6, 2));

		mockMvc.perform(get(tasks()).with(signedIn())
				.param("q", " docs ").param("status", "TODO").param("priority", "HIGH")
				.param("assigneeId", "none").param("page", "1").param("size", "5").param("sort", "dueDate,desc"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(TASK_ID.toString()))
				.andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.size").value(5))
				.andExpect(jsonPath("$.totalElements").value(6))
				.andExpect(jsonPath("$.totalPages").value(2));

		verify(taskService).list(PROJECT_ID, ME,
				new TaskFilter("docs", TaskStatus.TODO, TaskPriority.HIGH, null, true),
				new TaskSort(TaskSort.Field.DUE_DATE, Sort.Direction.DESC), 1, 5);
	}

	@Test
	void listDefaultsToNewestFirstAndTwentyPerPage() throws Exception {
		when(taskService.list(any(), any(), any(), any(), anyInt(), anyInt()))
				.thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

		mockMvc.perform(get(tasks()).with(signedIn()).param("assigneeId", ME.toString())).andExpect(status().isOk());

		verify(taskService).list(PROJECT_ID, ME, new TaskFilter(null, null, null, ME, false), TaskSort.DEFAULT, 0, 20);
	}

	@Test
	void listRejectsBadParameters() throws Exception {
		for (String[] param : new String[][] { { "status", "OPEN" }, { "priority", "urgent" },
				{ "assigneeId", "bob" }, { "size", "101" }, { "size", "0" }, { "page", "-1" }, { "sort", "title" },
				{ "sort", "dueDate,sideways" } }) {
			mockMvc.perform(get(tasks()).with(signedIn()).param(param[0], param[1]))
					.andExpect(status().isBadRequest());
		}
		verifyNoInteractions(taskService);
	}

}
