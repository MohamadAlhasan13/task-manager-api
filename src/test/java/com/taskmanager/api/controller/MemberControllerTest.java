package com.taskmanager.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskmanager.api.config.SecurityConfig;
import com.taskmanager.api.dto.MemberResponse;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.security.CurrentUser;
import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.service.MemberService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Web layer of /api/projects/{id}/members. */
@WebMvcTest(MemberController.class)
@Import({ SecurityConfig.class, JsonSecurityErrorHandler.class, CurrentUser.class })
class MemberControllerTest {

	private static final UUID ME = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID PROJECT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

	private static final UUID BOB = UUID.fromString("33333333-3333-3333-3333-333333333333");

	private static final String MEMBERS = "/api/projects/" + PROJECT_ID + "/members";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private MemberService memberService;

	private static RequestPostProcessor signedIn() {
		return jwt().jwt(token -> token.subject(ME.toString()));
	}

	@Test
	void listReturnsMembersWithTheOwnerFlag() throws Exception {
		when(memberService.list(PROJECT_ID, ME)).thenReturn(List.of(
				new MemberResponse(ME, "Alice", "alice@example.com", true, Instant.parse("2026-12-06T10:00:00Z")),
				new MemberResponse(BOB, "Bob", "bob@example.com", false, Instant.parse("2026-12-06T10:05:00Z"))));

		mockMvc.perform(get(MEMBERS).with(signedIn()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].userId").value(ME.toString()))
				.andExpect(jsonPath("$[0].owner").value(true))
				.andExpect(jsonPath("$[1].email").value("bob@example.com"))
				.andExpect(jsonPath("$[1].joinedAt").value("2026-12-06T10:05:00Z"));

		mockMvc.perform(get(MEMBERS)).andExpect(status().isUnauthorized());
	}

	@Test
	void addReturns201AndValidatesTheEmail() throws Exception {
		when(memberService.add(eq(PROJECT_ID), eq(ME), any()))
				.thenReturn(new MemberResponse(BOB, "Bob", "bob@example.com", false, Instant.now()));

		mockMvc.perform(post(MEMBERS).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\" Bob@Example.com \"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.userId").value(BOB.toString()))
				.andExpect(jsonPath("$.owner").value(false));

		mockMvc.perform(post(MEMBERS).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"not-an-email\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.email").exists());
	}

	@Test
	void addErrorsKeepTheirStatusAndMessage() throws Exception {
		when(memberService.add(eq(PROJECT_ID), eq(ME), any())).thenThrow(new NotFoundException("No user with this email"));
		mockMvc.perform(post(MEMBERS).with(signedIn()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"nobody@example.com\"}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("No user with this email"));
	}

	@Test
	void removeReturns204WithNoBody() throws Exception {
		mockMvc.perform(delete(MEMBERS + "/" + BOB).with(signedIn()))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));
		verify(memberService).remove(PROJECT_ID, ME, BOB);
	}

	@Test
	void removingTheOwnerIs409() throws Exception {
		doThrow(new ConflictException("The project owner can't be removed"))
				.when(memberService).remove(PROJECT_ID, ME, ME);

		mockMvc.perform(delete(MEMBERS + "/" + ME).with(signedIn()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("The project owner can't be removed"));

		mockMvc.perform(delete(MEMBERS + "/" + BOB)).andExpect(status().isUnauthorized());
		verify(memberService, never()).remove(PROJECT_ID, ME, BOB);
	}

}
