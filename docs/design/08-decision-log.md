# 8. Decision Log

Short log of decisions and corrections made during AI-assisted development (spec section 16: "Maintain a short log of prompts, decisions and corrections").

| ID | Date | Decision / correction | Reason |
|---|---|---|---|
| D-01 | 2026-12-04 | Spring Boot 4.2.0 / Java 21 generated with Spring Initializr. The generated `pom.xml` said `4.2.0.RELEASE`; corrected to `4.2.0` | Maven Central publishes Boot 4 without the `.RELEASE` suffix, so the build couldn't resolve it |
| D-02 | 2026-12-04 | Maven builds on the dev laptop use `MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT` | Antivirus HTTPS scanning re-signs traffic; Java didn't trust it. This uses the Windows certificate store instead of disabling checks |
| D-03 | 2026-12-04 | Frontend uses **TypeScript 5.9.3**, not 7.0.2 | Avast blocked the TypeScript 7.0.2 package as malicious. We didn't bypass the block. 5.9.3 fully supports the stack; upgrading later is one line once 7.x is confirmed safe |
| D-04 | 2026-12-04 | `"strict": true` set explicitly in both tsconfig files | TS 7 enables strict mode by default; 5.9 does not. Keeps the same safety checks |
| D-05 | 2026-12-04 | Local Docker PostgreSQL on host port **5433** | Port 5432 was already used on the dev laptop |
| D-06 | 2026-12-04 | API runs on port **8081** on the dev laptop (default stays 8080 via `PORT`) | Port 8080 is used by a local Oracle XE install |
| D-07 | 2026-12-04 | Testcontainers integration test is skipped when Docker isn't running (`disabledWithoutDocker`) | Lets the web-layer tests run anywhere; full tests run when Docker is on (always in CI) |
| D-08 | 2026-12-04 | JWT kept in React memory only; no refresh token | Spec section 11 (V1): require login after reload |
| D-09 | 2026-12-04 | Non-members get **404**, members without permission get **403**, changes to archived projects get **409** | Spec: 404 for "missing or inaccessible"; 409 for conflicts. Hides the existence of other people's projects |
| D-10 | 2026-12-04 | Status and priority stored as `varchar` + CHECK, not PostgreSQL enums | Simpler migrations; maps directly to Java enums |
| D-11 | 2026-12-04 | Assignee membership enforced in the service layer; member removal unassigns tasks in the same transaction | Spec section 8 says to enforce it in the service layer |
| D-12 | 2026-12-04 | Design documents kept in `task-manager-api/docs/design` as Markdown with Mermaid diagrams | Versioned with the code, reviewed in a PR, rendered by GitHub |
| D-13 | 2026-12-05 | Spring profiles `local` (default) and `prod`; local reads `LOCAL_DB_*` with docker defaults, prod reads required `DB_*` with no defaults | Team lead review: separate local and production config. A machine-wide `DB_PASSWORD` broke local startup; a missing prod variable must fail fast instead of falling back to localhost |
| D-14 | 2026-12-06 | RLS is enabled with no policies on every table, in every environment (`V5`), not only on Supabase | Spec section 11: no public data access through Supabase's Data API. The backend connects as the table owner, which RLS doesn't apply to. Running the same migrations everywhere keeps local, test and Supabase schemas identical |
| D-15 | 2026-12-06 | Entities have only `@ManyToOne` links (loaded lazily), no `@OneToMany` collections | Lists such as a project's tasks are paginated and filtered queries, not collections. This avoids loading large collections by accident and N+1 queries |
| D-16 | 2026-12-06 | "Not blank" CHECKs use `column ~ '\S'` instead of `length(btrim(column)) > 0` | Correction: a test showed `btrim()` only removes spaces, so a comment made of tabs was accepted. Fixed before any migration reached a shared database |
| D-17 | 2026-12-06 | JWTs are issued and validated with Spring Security's OAuth2 resource-server support (Nimbus), not a hand-written filter or a third-party JWT library | Spring's own, maintained code checks signature, algorithm, expiry and issuer. A custom filter is a common source of security bugs |
| D-18 | 2026-12-06 | Login gives the same 401 message for an unknown email and a wrong password, and checks a dummy BCrypt hash when the email is unknown | Neither the message nor the response time reveals which emails are registered |
| D-19 | 2026-12-06 | Passwords are limited to 72 **bytes** (UTF-8), not only 72 characters | BCrypt uses only the first 72 bytes, and Spring's encoder rejects longer input with an exception that would become a 500 |
| D-20 | 2026-12-06 | The Bearer header is ignored on `/api/auth/**` | A stale or expired token still held by the browser must not turn a valid login or registration into a 401 |
| D-21 | 2026-12-06 | The `local` profile has a committed, clearly labelled development-only JWT key (`LOCAL_JWT_SECRET` overrides it); `prod` requires `JWT_SECRET` with no default | Same pattern as the database settings (D-13): local runs need no setup, and production can't fall back to a known key |
| D-22 | 2026-12-06 | Project checks run in one place (`ProjectAccess`) and in a fixed order: 404 not a member → 409 archived → 403 not the owner | Applies D-09 the same way on every endpoint. An outsider always gets 404, even for an archived project, so nothing about it leaks |
| D-23 | 2026-12-06 | `PATCH /api/projects/{id}` changes only the fields sent; an empty or blank `description` clears it, a blank `name` is a 400 | Lets the frontend send one field at a time. The description is optional, so clearing it must be possible; the name is required |
| D-24 | 2026-12-06 | The project list is one query that returns each project with my role and its member count (constructor query with a count subquery) | No N+1 queries for `memberCount`, and no entities loaded just to build a summary |
| D-25 | 2026-12-06 | Members are listed owner first, then by name (ignoring case), then email | A stable, predictable order for the members page |
| D-26 | 2026-12-06 | Removing a member unassigns their tasks in that project with one bulk `UPDATE` (which also sets `updated_at`) in the same transaction | Spec section 8 / D-11. One statement instead of loading every task |
| D-27 | 2026-12-06 | `PATCH /api/tasks/{id}` uses a request class with setters that record which fields were sent: a field left out stays as it is, `null` clears an optional field (description, assignee, due date), and `null` for `title` or `priority` is a 400 | A record can't tell "left out" from `null`. The frontend needs both: send one field, or remove an assignee or due date |
| D-28 | 2026-12-06 | The task list returns our own `{ content, page, size, totalElements, totalPages }`, not Spring's `Page` | Spring warns that `Page`'s JSON form is not a stable API; the frontend needs a fixed shape |
| D-29 | 2026-12-06 | Task list sorting accepts only `createdAt` and `dueDate`, puts tasks without a due date last in both directions, and breaks ties by id; page size is 1–100 | Spec FR-09. Sorting by any column would let clients sort by unindexed or internal fields. The id tie-break keeps pages from overlapping or skipping tasks |
| D-30 | 2026-12-06 | `%` and `_` in the search text are matched literally | Otherwise searching for "100%" or "a_b" would match unrelated titles |
| D-31 | 2026-12-06 | A member who isn't the assignee gets 403 when changing a task's status; an outsider gets 404 "Task not found" | Spec FR-07 and D-09: members can see the task, so 403 is honest; outsiders must not learn the task exists |
| D-32 | 2026-12-06 | Dashboard lists (`overdueTasks`, `myTasks`) hold at most 50 tasks, and the response adds `overdueCount` and `myTaskCount` with the full totals | A dashboard shouldn't return an unbounded list; the totals still show the real numbers. Agreed with the user before implementing |
| D-33 | 2026-12-06 | Status counts come from one grouped `count` query and are filled in with 0 for missing statuses; the lists are two small paged queries | The dashboard never loads all of a project's tasks, and the frontend always gets all three statuses |
| D-34 | 2026-12-06 | Comments are read oldest first with their authors in one query (ties by id); any member, owner included, may comment; adding a comment to an archived project's task is a 409 | Spec FR-10 and the archived rule (D-22). Editing and deleting comments stay out of V1 (open question) |

## Open assumptions (need team lead confirmation)
See the "Open questions" section of the [requirements summary](01-requirements-summary.md#open-questions-for-the-team-lead): un-archiving, ownership transfer, editing/deleting comments, JWT lifetime.
