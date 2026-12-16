package com.taskmanager.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.dto.CreateProjectRequest;
import com.taskmanager.api.dto.ProjectResponse;
import com.taskmanager.api.dto.ProjectRole;
import com.taskmanager.api.dto.ProjectSummary;
import com.taskmanager.api.dto.UpdateProjectRequest;
import com.taskmanager.api.dto.UserSummary;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.ForbiddenException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.service.ProjectService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Web layer of /api/projects: status codes, validation, JSON shape and authentication. */
@WebMvcTest(ProjectController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, CurrentUser.class })
class ProjectControllerTest {

	private static final UUID ME = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID PROJECT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

	private static final ProjectResponse PROJECT = new ProjectResponse(PROJECT_ID, "Website", "Redesign", false,
			new UserSummary(ME, "Alice", "alice@example.com"), ProjectRole.OWNER,
			Instant.parse("2026-12-06T10:00:00Z"), Instant.parse("2026-12-06T11:00:00Z"), 3);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ProjectService projectService;

	private static RequestPostProcessor signedIn() {
		return jwt().jwt(token -> token.subject(ME.toString()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.with(signedIn()).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	@Test
	void everyEndpointRequiresAToken() throws Exception {
		mockMvc.perform(get("/api/projects")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/projects/" + PROJECT_ID)).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/archive")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/unarchive")).andExpect(status().isUnauthorized());
	}

	@Test
	void listReturnsMyProjectsAndPassesTheArchivedFilter() throws Exception {
		when(projectService.list(ME, null)).thenReturn(
				List.of(new ProjectSummary(PROJECT_ID, "Website", false, ProjectRole.OWNER, 2)));

		mockMvc.perform(get("/api/projects").with(signedIn()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(PROJECT_ID.toString()))
				.andExpect(jsonPath("$[0].myRole").value("OWNER"))
				.andExpect(jsonPath("$[0].memberCount").value(2))
				.andExpect(jsonPath("$[0].archived").value(false));

		mockMvc.perform(get("/api/projects?archived=true").with(signedIn())).andExpect(status().isOk());
		verify(projectService).list(ME, true);

		mockMvc.perform(get("/api/projects?archived=maybe").with(signedIn()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid value for parameter 'archived'"));
	}

	@Test
	void createReturns201WithLocationAndTheProject() throws Exception {
		when(projectService.create(eq(ME), any())).thenReturn(PROJECT);

		mockMvc.perform(json(post("/api/projects"), "{\"name\":\"  Website \",\"description\":\"Redesign\"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/projects/" + PROJECT_ID))
				.andExpect(jsonPath("$.name").value("Website"))
				.andExpect(jsonPath("$.owner.email").value("alice@example.com"))
				.andExpect(jsonPath("$.owner.passwordHash").doesNotExist())
				.andExpect(jsonPath("$.myRole").value("OWNER"))
				.andExpect(jsonPath("$.version").value(3))
				.andExpect(jsonPath("$.createdAt").value("2026-12-06T10:00:00Z"));

		ArgumentCaptor<CreateProjectRequest> request = ArgumentCaptor.forClass(CreateProjectRequest.class);
		verify(projectService).create(eq(ME), request.capture());
		assertThat(request.getValue().name()).isEqualTo("Website");
	}

	@Test
	void createValidatesNameAndDescription() throws Exception {
		mockMvc.perform(json(post("/api/projects"), "{\"name\":\"  \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.name").exists());

		mockMvc.perform(json(post("/api/projects"),
				"{\"name\":\"%s\",\"description\":\"%s\"}".formatted("n".repeat(101), "d".repeat(2001))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.name").exists())
				.andExpect(jsonPath("$.fieldErrors.description").exists());

		verify(projectService, never()).create(any(), any());
	}

	@Test
	void getMapsAccessErrorsToStatusCodes() throws Exception {
		when(projectService.get(PROJECT_ID, ME)).thenReturn(PROJECT);
		mockMvc.perform(get("/api/projects/" + PROJECT_ID).with(signedIn()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value("Redesign"));

		UUID hidden = UUID.randomUUID();
		when(projectService.get(hidden, ME)).thenThrow(new NotFoundException("Project not found"));
		mockMvc.perform(get("/api/projects/" + hidden).with(signedIn()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Project not found"));

		mockMvc.perform(get("/api/projects/not-a-uuid").with(signedIn()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void patchPassesOnlyTheGivenFieldsAndValidatesThem() throws Exception {
		when(projectService.update(eq(PROJECT_ID), eq(ME), any())).thenReturn(PROJECT);

		mockMvc.perform(json(patch("/api/projects/" + PROJECT_ID), "{\"description\":\"\",\"version\":0}"))
				.andExpect(status().isOk());
		ArgumentCaptor<UpdateProjectRequest> request = ArgumentCaptor.forClass(UpdateProjectRequest.class);
		verify(projectService).update(eq(PROJECT_ID), eq(ME), request.capture());
		assertThat(request.getValue().name()).isNull();
		assertThat(request.getValue().description()).isEmpty();

		mockMvc.perform(json(patch("/api/projects/" + PROJECT_ID), "{\"name\":\" \",\"version\":0}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.name").value("must not be blank"));
	}

	@Test
	void patchNeedsTheVersion() throws Exception {
		// D-44: leaving the version out would skip the conflict check, so it is a 400.
		mockMvc.perform(json(patch("/api/projects/" + PROJECT_ID), "{\"name\":\"X\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.version").value("must not be null"));
		verify(projectService, never()).update(any(), any(), any());
	}

	@Test
	void ownerOnlyAndArchivedErrorsKeepTheirStatus() throws Exception {
		when(projectService.update(eq(PROJECT_ID), eq(ME), any()))
				.thenThrow(new ForbiddenException("Only the project owner can do this"));
		mockMvc.perform(json(patch("/api/projects/" + PROJECT_ID), "{\"name\":\"X\",\"version\":0}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Only the project owner can do this"));

		when(projectService.archive(PROJECT_ID, ME)).thenThrow(new ConflictException("Project is already archived"));
		mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/archive").with(signedIn()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Project is already archived"));

		when(projectService.unarchive(PROJECT_ID, ME)).thenThrow(new ConflictException("Project is not archived"));
		mockMvc.perform(post("/api/projects/" + PROJECT_ID + "/unarchive").with(signedIn()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Project is not archived"));
	}

}
