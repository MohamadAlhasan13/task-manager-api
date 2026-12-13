# Phase 1 Design Documents

Design for the Task Management System (both `task-manager-api` and `task-manager-web`), prepared for team lead review before Phase 2 starts.

| # | Document | Contents |
|---|---|---|
| 1 | [Requirements summary](01-requirements-summary.md) | Goal, roles, FR-01 to FR-11, business rules, non-functional requirements, open questions |
| 2 | [User stories](02-user-stories.md) | 20 stories with acceptance criteria + the acceptance journey |
| 3 | [ERD and database design](03-erd.md) | Diagram, tables, constraints, indexes, migration plan |
| 4 | [Architecture](04-architecture.md) | System diagram, backend layers, request flow, authorization model, environments |
| 5 | [API outline](05-api-outline.md) | Every endpoint with role, request, response and status codes |
| 6 | [Screen sketches](06-screen-sketches.md) | Wireframes for the six screens, navigation map, mobile and accessibility notes |
| 7 | [AI research and example prompt](07-ai-research.md) | AI agents, LLM limits, prompt engineering, example prompt for the review |
| 8 | [Decision log](08-decision-log.md) | Decisions and corrections made so far |
| 9 | [Optimistic locking evaluation](09-optimistic-locking.md) | Team lead request after Phase 2: how lost updates happen today, the options compared, and a recommendation |
| 10 | [Permissions](10-permissions.md) | Phase 4: who may do what on every endpoint, what the screens show each role, and where each rule is tested |

Diagrams are written in Mermaid and render automatically on GitHub.
