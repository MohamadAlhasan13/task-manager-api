package com.taskmanager.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskmanager.api.dto.DashboardResponse;
import com.taskmanager.api.dto.TaskResponse;
import com.taskmanager.api.entity.Project;
import com.taskmanager.api.entity.Task;
import com.taskmanager.api.entity.TaskStatus;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.NotFoundException;
import com.taskmanager.api.mapper.ProjectMapper;
import com.taskmanager.api.mapper.TaskMapper;
import com.taskmanager.api.repository.StatusCount;
import com.taskmanager.api.repository.TaskRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class DashboardServiceTest {

	/** 23:30 UTC: still Dec 6 in UTC, already Dec 7 in Asia. */
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T23:30:00Z"), ZoneOffset.UTC);

	private final TaskRepository tasks = mock(TaskRepository.class);

	private final ProjectAccess access = mock(ProjectAccess.class);

	private final DashboardService service = new DashboardService(tasks, access,
			new TaskMapper(CLOCK, new ProjectMapper()), CLOCK);

	private final UUID projectId = UUID.randomUUID();

	private final UUID me = UUID.randomUUID();

	private final Project project = new Project(new User("O", "o@example.com", "h"), "Website", null);

	private Page<Task> page(long total, String... titles) {
		List<Task> content = java.util.Arrays.stream(titles).map(title -> new Task(project, title)).toList();
		return new PageImpl<>(content, PageRequest.of(0, DashboardService.LIST_LIMIT), total);
	}

	@Test
	void countsEveryStatusIncludingZeros() {
		when(tasks.countByStatus(projectId)).thenReturn(List.of(new StatusCount(TaskStatus.DONE, 7)));
		when(tasks.findByProject_IdAndStatusNotAndDueDateBefore(any(), any(), any(), any())).thenReturn(page(0));
		when(tasks.findByProject_IdAndAssignee_IdAndStatusNot(any(), any(), any(), any())).thenReturn(page(0));

		DashboardResponse dashboard = service.get(projectId, me);

		assertThat(dashboard.projectId()).isEqualTo(projectId);
		assertThat(dashboard.statusCounts()).containsExactly(java.util.Map.entry(TaskStatus.TODO, 0L),
				java.util.Map.entry(TaskStatus.IN_PROGRESS, 0L), java.util.Map.entry(TaskStatus.DONE, 7L));
		assertThat(dashboard.overdueTasks()).isEmpty();
		assertThat(dashboard.myTasks()).isEmpty();
	}

	@Test
	void listsAreCappedTodayIsUtcAndTotalsAreReturned() {
		when(tasks.countByStatus(projectId)).thenReturn(List.of());
		when(tasks.findByProject_IdAndStatusNotAndDueDateBefore(any(), any(), any(), any()))
				.thenReturn(page(120, "Late"));
		when(tasks.findByProject_IdAndAssignee_IdAndStatusNot(any(), any(), any(), any()))
				.thenReturn(page(3, "Mine 1", "Mine 2", "Mine 3"));

		DashboardResponse dashboard = service.get(projectId, me);

		assertThat(dashboard.overdueCount()).isEqualTo(120);
		assertThat(dashboard.overdueTasks()).extracting(TaskResponse::title).containsExactly("Late");
		assertThat(dashboard.myTaskCount()).isEqualTo(3);
		assertThat(dashboard.myTasks()).hasSize(3);

		ArgumentCaptor<Pageable> overduePage = ArgumentCaptor.forClass(Pageable.class);
		verify(tasks).findByProject_IdAndStatusNotAndDueDateBefore(eq(projectId), eq(TaskStatus.DONE),
				eq(LocalDate.of(2026, 12, 6)), overduePage.capture());
		assertThat(overduePage.getValue().getPageSize()).isEqualTo(50);
		assertThat(overduePage.getValue().getSort().getOrderFor("dueDate").isAscending()).isTrue();

		ArgumentCaptor<Pageable> myPage = ArgumentCaptor.forClass(Pageable.class);
		verify(tasks).findByProject_IdAndAssignee_IdAndStatusNot(eq(projectId), eq(me), eq(TaskStatus.DONE),
				myPage.capture());
		assertThat(myPage.getValue().getPageSize()).isEqualTo(50);
		assertThat(myPage.getValue().getSort().getOrderFor("dueDate").getNullHandling())
				.isEqualTo(Sort.NullHandling.NULLS_LAST);
	}

	@Test
	void nonMembersGet404() {
		when(access.requireMember(projectId, me)).thenThrow(new NotFoundException("Project not found"));

		assertThatThrownBy(() -> service.get(projectId, me)).isInstanceOf(NotFoundException.class);
	}

}
