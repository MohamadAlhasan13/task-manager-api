package com.taskmanager.api.repository;

import com.taskmanager.api.entity.Task;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Builds the task list query from a {@link TaskFilter}. All filters are combined with AND. */
public final class TaskSpecifications {

	private static final char LIKE_ESCAPE = '\\';

	private TaskSpecifications() {
	}

	public static Specification<Task> inProjectMatching(UUID projectId, TaskFilter filter) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			predicates.add(cb.equal(root.get("project").get("id"), projectId));
			if (filter.titleContains() != null) {
				String pattern = "%" + escapeLike(filter.titleContains().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(cb.like(cb.lower(root.get("title")), pattern, LIKE_ESCAPE));
			}
			if (filter.status() != null) {
				predicates.add(cb.equal(root.get("status"), filter.status()));
			}
			if (filter.priority() != null) {
				predicates.add(cb.equal(root.get("priority"), filter.priority()));
			}
			if (filter.unassigned()) {
				predicates.add(cb.isNull(root.get("assignee")));
			}
			else if (filter.assigneeId() != null) {
				predicates.add(cb.equal(root.get("assignee").get("id"), filter.assigneeId()));
			}
			return cb.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** So that {@code %} and {@code _} typed by the user are matched literally. */
	static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
