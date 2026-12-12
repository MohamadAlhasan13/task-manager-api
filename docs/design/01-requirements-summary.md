# 1. Requirements Summary

Source: *Task Management System – Software Requirements & Training Assignment, v1.0*.

## Goal
A web application where users organize projects, assign tasks, track progress and collaborate. It should show the full lifecycle: requirements → database design → implementation → tests → deployment, with responsible AI-assisted development.

## Technology
| Layer | Choice |
|---|---|
| Frontend | React 19, TypeScript 5.9 (strict), Vite, React Router, CSS |
| Backend | Java 21, Spring Boot 4.2 (Web MVC, Data JPA, Security, Validation) |
| Database | Supabase PostgreSQL via JDBC; schema managed by Flyway |
| Tools | Git, GitHub, Postman, Docker, IntelliJ IDEA, VS Code, Claude Code |
| Later (Phase 7) | Spring AI + an LLM provider |

## Roles
| Role | Can do |
|---|---|
| **Registered user** | Create projects (and become their owner); see only projects they belong to |
| **Project owner** | Everything in their project: edit/archive/restore project, manage members, create/edit/assign/delete tasks, change any status, comment |
| **Project member** | View the project and its tasks, change the status of tasks **assigned to them**, read and add comments |
| **Non-member** | Nothing. Project data is invisible (404) |

There is no global administrator in V1.

## Functional requirements
| ID | Requirement | Key rules |
|---|---|---|
| FR-01 | Registration | Name, unique email, password. Validate input, hash password |
| FR-02 | Login | Returns an expiring JWT. Logout = client forgets the token |
| FR-03 | Profile | View own profile. Never expose the password hash |
| FR-04 | Projects | Create, list, view, edit, archive, restore (D-47). Name, description, owner, timestamps |
| FR-05 | Membership | Owner adds existing users by email and removes members. Owner can't remove themselves. Removing a member unassigns their tasks atomically |
| FR-06 | Tasks | Owner creates, edits, assigns, deletes. Title required; description, assignee and due date optional. Assignee must be a member |
| FR-07 | Status | TODO → IN_PROGRESS → DONE. Owner or the assigned member may change it. Members can't edit other fields |
| FR-08 | Priority | LOW, MEDIUM, HIGH. Default MEDIUM |
| FR-09 | Search | Search title; filter by status, priority, assignee; paginate; sort by created date or due date |
| FR-10 | Comments | Members and owner add and read comments, shown with author and time |
| FR-11 | Dashboard | Counts by status, overdue tasks, tasks assigned to me. Overdue = due date before today (UTC) and status ≠ DONE |

## Business rules
- Archived projects stay readable but can't be modified (including their tasks, members and comments) until the owner restores them.
- New tasks start as **TODO**.
- Deleting a task deletes its comments in the same transaction.
- Members can edit and delete only their own comments, not other people's (the owner included) (D-48).
- Non-members can't access any project data.
- Timestamps are stored in UTC. Due dates are date-only. "Today" is the current UTC date.

## Non-functional requirements
| Area | Requirement |
|---|---|
| Architecture | Browser → Spring Boot REST API → PostgreSQL. The browser never gets DB credentials. AI calls also go through the backend |
| Security | BCrypt passwords; JWT signature and expiry checks; CORS limited to the frontend origin; secrets in environment variables; HTTPS when deployed; parameterized queries; Supabase public data access disabled or locked down with RLS |
| API | JSON DTOs (never entities); one error format; 201 create, 204 delete, 400 validation, 401 unauthenticated, 403 forbidden, 404 missing or inaccessible, 409 conflict; OpenAPI or Postman docs |
| Frontend | Reusable components, typed API client, routing, protected pages; loading/empty/error/success states; desktop and mobile; accessible labels and keyboard navigation; hide unavailable actions but rely on the backend for enforcement |
| Auth storage | Access token kept in memory only; reload requires login (V1) |
| Testing | JUnit + Mockito service tests; integration tests on a separate PostgreSQL DB; frontend component tests; full user journey with two accounts and a non-member |
| Process | Feature branch per piece of work; meaningful commits; PR with summary and test evidence; team lead approval |

## Out of scope for V1
Billing, file uploads, real-time chat, mobile apps, external notifications (email/push). AI features come after the core system is accepted.

## Open questions for the team lead
Answered by the team lead on 2026-12-13 (decision D-47):

| # | Question | Answer |
|---|---|---|
| 1 | Should archived projects be restorable (un-archive)? | **Yes.** The owner can restore an archived project, and it can be changed again |
| 2 | Can an owner transfer ownership? | **No.** The creator stays the owner |
| 3 | Can members edit or delete their own comments? | **Yes**, their own only, and not on an archived project |
| 4 | JWT lifetime? | **60 minutes**, no refresh token (as built) |
