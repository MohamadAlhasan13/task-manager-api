# Task Manager API

[![CI](https://github.com/MohamadAlhasan13/task-manager-api/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/MohamadAlhasan13/task-manager-api/actions/workflows/ci.yml)

Spring Boot REST API for the Task Management System training project.

**Status:** Phase 4 (integration) done, waiting for the team lead's review. The API covers every V1 requirement: registration and login with JWT, projects and members (archive and restore), tasks with status, priority, search and paging, comments (authors can edit and delete their own) and a project dashboard. The frontend runs against it, with end-to-end tests in its CI. It runs on Supabase PostgreSQL in the `prod` profile. Results: [docs/test-results.md](docs/test-results.md) · Permissions: [docs/design/10-permissions.md](docs/design/10-permissions.md).

| Phase | Status |
|---|---|
| 1. Planning (design documents, starter projects) | ✅ Approved |
| 2. Backend (migrations, Supabase, auth, authorization, project and task APIs, Postman) | ✅ Approved |
| 3. Frontend ([task-manager-web](https://github.com/MohamadAlhasan13/task-manager-web), screens built against this API contract) | ✅ Approved (review notes done) |
| 4. Integration (frontend on this API, end-to-end tests, permissions table) | ✅ Done, waiting for review |
| 5. Quality · 6. Delivery · 7. AI | Planned |

## Stack
Java 21, Spring Boot 4.2 (Web MVC, Data JPA, Security, Validation), PostgreSQL (Supabase), Flyway, JUnit 5, Mockito, Testcontainers.

## Package layout (`com.taskmanager.api`)
| Package | Purpose |
|---|---|
| `controller` | REST endpoints. Return DTOs, never entities |
| `service` | Business logic, authorization, `@Transactional` |
| `repository` | Spring Data JPA repositories |
| `entity` | JPA entities (schema owned by Flyway) |
| `dto` | Request/response records with validation |
| `mapper` | Entity ↔ DTO mapping |
| `security` | JWT issuing and validation, current user, 401/403 JSON responses |
| `config` | Security filter chain, CORS, beans |
| `exception` | `ApiError` and the global exception handler |

## Database schema
Flyway migrations in `src/main/resources/db/migration` create the schema when the app starts:

| Migration | Creates |
|---|---|
| `V1__create_users.sql` | `users` |
| `V2__create_projects_and_members.sql` | `projects`, `project_members` |
| `V3__create_tasks.sql` | `tasks` |
| `V4__create_comments.sql` | `comments` |
| `V5__enable_row_level_security.sql` | Row-level security with no policies, which blocks Supabase's public Data API |
| `V6__add_version_columns.sql` | `version` on `projects` and `tasks` (optimistic locking, D-43) |
| `V7__comment_edits.sql` | `version` and `edited_at` on `comments` (D-48) |

Hibernate only validates the schema (`ddl-auto: validate`) and never changes it. Applied migrations are never edited; a change goes in a new `V<n>__...sql` file. Tables, constraints and indexes are described in [docs/design/03-erd.md](docs/design/03-erd.md).

## Configuration profiles
| File | Used when | Database |
|---|---|---|
| `application.yml` | Always | Shared settings only (JPA, Flyway, port, error output). No connection details. |
| `application-local.yml` | Default (no `SPRING_PROFILES_ACTIVE`) | The project's local Supabase database on `localhost:54322`, database `postgres`, user/password `postgres` (the Supabase CLI's standard local values). Override with `LOCAL_DB_URL`, `LOCAL_DB_USERNAME`, `LOCAL_DB_PASSWORD`. |
| `application-prod.yml` | `SPRING_PROFILES_ACTIVE=prod` | Supabase. `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `FRONTEND_ORIGIN` are **required** and have no defaults, so a missing value stops startup. |

The local profile reads `LOCAL_DB_*` rather than `DB_*`. A machine-wide `DB_PASSWORD` set for another project can't break local runs, and the local profile can never reach the production database by accident. `.env.example` lists every variable. Spring doesn't load that file itself: set the variables in your shell, your IntelliJ run configuration or your hosting platform.

## Running locally
1. Start the database: with Docker Desktop running, `npx supabase start` in this folder. It starts a local Supabase just for this project (settings in [supabase/config.jsonc](supabase/config.jsonc)): PostgreSQL 17 on port 54322 and **Supabase Studio at http://localhost:54323**, whose Table Editor shows the tables and rows. Only the database, its API gateway and Studio run; auth, storage, realtime and the other Supabase services are switched off because the app doesn't use them. The first start downloads the images and takes a few minutes. `npx supabase stop` stops it and keeps the data.
2. Start the API. No environment variables are needed:
   ```
   ./mvnw spring-boot:run
   ```
   If something else already uses port 8080, pick another one: `PORT=8081 ./mvnw spring-boot:run` (bash) or `$env:PORT=8081; ./mvnw spring-boot:run` (PowerShell).
3. Check it: `GET http://localhost:8080/api/health` returns `{"status":"UP",...}`. Any other `/api/**` URL returns 401 with a JSON error.
4. **With the frontend:** in `task-manager-web`, `npm run seed:demo` fills this database with demo accounts and projects through the API, and `npm run dev:api` starts the screens against it (see the frontend README, "Running against the real API"). The local profile already allows the dev server's origin, `http://localhost:5173`.
5. **Start over:** `npx supabase db reset` empties the local database; the next start of the API creates the schema again.

Flyway, not the Supabase CLI, owns the schema: the CLI's own migrations and seed are switched off in `supabase/config.jsonc`, and the tables live in the `public` schema.

## Authentication
| Endpoint | Body | Result |
|---|---|---|
| `POST /api/auth/register` | `{ name, email, password }` | 201 user (no password data). 409 if the email is taken (ignoring case) |
| `POST /api/auth/login` | `{ email, password }` | 200 `{ accessToken, tokenType: "Bearer", expiresIn, user }`. 401 "Invalid email or password" |
| `GET /api/users/me` | – | 200 current user. Needs `Authorization: Bearer <accessToken>` |

Passwords are hashed with BCrypt and must be 8–72 characters and at most 72 bytes. Tokens are HS256 JWTs signed with `JWT_SECRET` and valid for `JWT_EXPIRATION_MINUTES` (default 60). There are no refresh tokens: after expiry the user logs in again. Logout is done by the frontend dropping the token.

Locally nothing needs to be set: the `local` profile has a development-only signing key (`LOCAL_JWT_SECRET` overrides it). In `prod`, `JWT_SECRET` is required, and the app won't start if it's missing, not base64, or shorter than 32 bytes:
```
openssl rand -base64 32
```

Try it with Postman: import `docs/postman/task-manager-api.postman_collection.json`, set `baseUrl`, and run the collection. The Auth folder registers a fresh user, logs in, and stores the token for the protected requests. The "Projects & Members" folder then adds a member and an outsider and checks every permission rule. The "Tasks" folder covers the task rules, search, filters, sorting and paging, and "Comments & Dashboard" covers comments and the dashboard.

## Projects and members
All endpoints need `Authorization: Bearer <accessToken>`. A user only sees projects they belong to.

| Endpoint | Who | Result |
|---|---|---|
| `POST /api/projects` `{ name, description? }` | Any user | 201 project with a `Location` header. The creator becomes the owner and first member |
| `GET /api/projects?archived=true\|false` | Any user | 200 my projects (`myRole`, `memberCount`), newest first. No filter returns both |
| `GET /api/projects/{id}` | Member | 200 project with `owner` and `myRole` |
| `PATCH /api/projects/{id}` `{ name?, description? }` | Owner | 200. Only the fields sent change; `"description": ""` clears it |
| `POST /api/projects/{id}/archive` | Owner | 200 `archived: true`. 409 if it is already archived |
| `POST /api/projects/{id}/unarchive` | Owner | 200 `archived: false`: the project can be changed again. 409 if it isn't archived |
| `GET /api/projects/{id}/members` | Member | 200 members, owner first |
| `POST /api/projects/{id}/members` `{ email }` | Owner | 201 member. 404 no user with this email, 409 already a member |
| `DELETE /api/projects/{id}/members/{userId}` | Owner | 204. Their tasks in the project become unassigned. 409 for the owner |

Checks run in this order: **404** if the project doesn't exist or you aren't a member (so other people's projects stay hidden), then **409** if the request changes an archived project, then **403** if a member tries an owner-only action. Archived projects can still be read, and the owner can restore them.

## Tasks
| Endpoint | Who | Result |
|---|---|---|
| `POST /api/projects/{id}/tasks` `{ title, description?, assigneeId?, priority?, dueDate? }` | Owner | 201 task with a `Location` header. Starts as `TODO`; priority defaults to `MEDIUM` |
| `GET /api/projects/{id}/tasks` | Member | 200 one page of tasks (query below) |
| `GET /api/tasks/{id}` | Member | 200 |
| `PATCH /api/tasks/{id}` | Owner | 200. Only the fields sent change; `null` clears `description`, `assigneeId` or `dueDate` |
| `PATCH /api/tasks/{id}/status` `{ status, version }` | Owner or the assignee | 200. Any status can change to any other |
| `DELETE /api/tasks/{id}` | Owner | 204. The task's comments are deleted with it |

The assignee must be a member of the project (400 otherwise). A task is `overdue` when its due date is before today (UTC) and it isn't `DONE`. Tasks follow the same 404 → 409 → 403 order as projects: an outsider gets 404 "Task not found", and tasks of an archived project are read-only.

**Concurrent edits (optimistic locking, D-43, D-44):** tasks, projects and comments return a `version` that goes up on every change. Send it back as `version` (required) in `PATCH /api/tasks/{id}`, `PATCH /api/tasks/{id}/status`, `PATCH /api/projects/{id}` or `PATCH /api/tasks/{id}/comments/{commentId}`. If someone else changed the item since you loaded it, you get **409** "This task was changed by someone else. Reload it and try again." and nothing is overwritten. Leaving `version` out is a 400, so no request can skip the check. Hibernate's `@Version` check also stops two overlapping requests from overwriting each other, and removing a member increases the version of the tasks that get unassigned. Background: [optimistic locking evaluation](docs/design/09-optimistic-locking.md).

**List query:** `q` (title contains, ignoring case), `status`, `priority`, `assigneeId` (a user id or `none`), `page` (from 0), `size` (1–100, default 20), `sort` (`createdAt` or `dueDate`, then `,asc` or `,desc`; default `createdAt,desc`). Filters combine, and tasks without a due date always come last. The response is `{ content, page, size, totalElements, totalPages }`. Invalid values get a 400.

## Comments and dashboard
| Endpoint | Who | Result |
|---|---|---|
| `GET /api/tasks/{id}/comments` | Member | 200 comments, oldest first, each with `author` and `createdAt` |
| `POST /api/tasks/{id}/comments` `{ body }` | Member (owner included) | 201 comment. Body trimmed, 1–2000 characters. 409 on an archived project |
| `PATCH /api/tasks/{id}/comments/{commentId}` `{ body, version }` | The comment's author | 200 comment with `editedAt` set. 403 for anyone else, 409 on a stale `version` or an archived project |
| `DELETE /api/tasks/{id}/comments/{commentId}` | The comment's author | 204. 403 for anyone else, 409 on an archived project |
| `GET /api/projects/{id}/dashboard` | Member | 200 `{ projectId, statusCounts, overdueCount, overdueTasks, myTaskCount, myTasks }` |

- `statusCounts` always has `TODO`, `IN_PROGRESS` and `DONE`, with 0 for a status that has no tasks.
- `overdueTasks` are tasks due before today (UTC) that aren't `DONE`, oldest due date first.
- `myTasks` are my tasks that aren't `DONE`, soonest due date first, tasks without a due date last.
- Each list holds at most 50 tasks; `overdueCount` and `myTaskCount` are the full totals.
- Authors can edit and delete their own comments, nobody else's (D-48). Comments are deleted together with their task. An outsider gets 404, and archived projects stay readable.

## Running against Supabase
The `prod` profile connects to Supabase PostgreSQL. Flyway creates the schema (all migrations, V1–V7) on the first start.

1. **Create a project** at [supabase.com/dashboard](https://supabase.com/dashboard) (Free plan is enough). Save the database password; Supabase shows it only once (it can be reset later under Connect).
2. **Find the connection details:** click **Connect** at the top of the project → **Direct** (Connection string) → **Session pooler**. Use the session pooler: it works on IPv4 networks and supports prepared statements. The transaction pooler (port 6543) does not.
3. **Create `.env.prod`** (ignored by git) from `.env.example` and fill in:
   ```
   DB_URL=jdbc:postgresql://<host from "Connection parameters">:5432/postgres?sslmode=require
   DB_USERNAME=postgres.<project-ref>
   DB_PASSWORD=<database password>
   FRONTEND_ORIGIN=http://localhost:5173
   PORT=8081
   ```
   `DB_URL` may also be the `postgresql://...` URI that Supabase shows; the script converts it.
4. **Start the API:**
   ```
   .\scripts\run-prod.ps1
   ```
   The script reads `.env.prod`, generates a `JWT_SECRET` for the run if none is set, builds the jar if needed and starts it with `SPRING_PROFILES_ACTIVE=prod`. It stops with a clear message if a value is missing.
5. **Check it:** `GET http://localhost:8081/api/health`, then run the Postman collection with the `local` environment (see below).

Other platforms: set the same variables (`SPRING_PROFILES_ACTIVE=prod`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `FRONTEND_ORIGIN`, `JWT_SECRET`) in the environment and run the jar.

## Postman
- `docs/postman/task-manager-api.postman_collection.json`: 90 requests in 6 folders (health, auth, projects and members, tasks, optimistic locking, comments and dashboard). Run the folders in order; each run registers fresh users, so it can be repeated against the same database.
- `docs/postman/local.postman_environment.json`: `baseUrl = http://localhost:8081`. Select it in Postman, or edit `baseUrl` for another address.
- From the command line: `npx newman@6 run docs/postman/task-manager-api.postman_collection.json -e docs/postman/local.postman_environment.json`
- CI runs the same collection with Newman on every push and PR, against a **throwaway local PostgreSQL** service container on the CI runner, **not Supabase** (see below). The Supabase run in the test results was a one-off manual check.

## Tests
```
./mvnw test
```
- `HealthControllerTest`: web-layer test (public and protected routes, CORS allow and deny, 401 format). No database needed.
- `JsonSecurityErrorHandlerTest`: unit test of the filter-chain 401/403 JSON bodies.
- `GlobalExceptionHandlerTest`: one test per error type (400, 401, 403, 404, 405, 415, 409, non-standard codes, 500 without leaked details).
- `ConfigurationProfilesTest`: checks that the base config has no connection details, that local uses only local defaults, and that prod takes everything from required variables.
- `TaskManagerApiApplicationTests`: starts the full app on a random port against a throwaway Postgres container. It checks that the container is used and not the dev database, that Flyway ran, and real HTTP calls to the public and protected endpoints.
- `SchemaMigrationTest`: runs plain SQL against the migrated schema to check that the database itself enforces every rule: unique and normalized emails, not-blank and length limits, status/priority values and defaults, foreign keys, cascades (task → comments, project → members/tasks), blocked user deletes, indexes and row-level security.
- `AuthServiceTest` (Mockito): registration and login rules, including the same 401 for an unknown email and a wrong password, the dummy BCrypt check and the 72-byte limit.
- `JwtServiceTest`, `JwtConfigTest`, `CurrentUserTest`: token contents; rejection of expired, tampered, unsigned, foreign-key, wrong-issuer tokens; startup failure on a missing or short secret.
- `AuthControllerTest`: web layer of register, login and `/users/me` (status codes, validation, JSON shape, no password data, stale tokens ignored on login).
- `AuthFlowIntegrationTest`: the full flow over real HTTP on PostgreSQL: register, login, `/users/me`, duplicate email, BCrypt hashes in the database, and every rejected-token case.
- `ProjectAccessTest`, `ProjectServiceTest`, `MemberServiceTest` (Mockito): the 404 → 409 → 403 order, partial updates, archiving, adding and removing members, and unassigning tasks on removal.
- `ProjectControllerTest`, `MemberControllerTest`: web layer of the project and member endpoints (status codes, validation, `Location` header, JSON shape).
- `ProjectFlowIntegrationTest`: owner, member and outsider over real HTTP on PostgreSQL, including the member's tasks becoming unassigned in the database.
- `TaskServiceTest`, `TaskControllerTest`: task rules (assignee must be a member, owner-only edits, owner or assignee for the status, archived → 409), partial updates where `null` clears a field, overdue, sort parsing and every rejected query parameter.
- `TaskFlowIntegrationTest`: owner, member and outsider over real HTTP on PostgreSQL, plus search, combined filters, sorting with tasks without a due date last, paging without overlaps, and comments deleted with their task.
- `CommentServiceTest`, `DashboardServiceTest`, `CommentAndDashboardControllerTest`: comment rules and validation, status counts with zeros, "today" in UTC, the 50-task limit with totals.
- `CommentDashboardIntegrationTest`: comments from owner and member oldest first, outsiders, archived projects, and dashboard numbers checked against tasks in PostgreSQL (including 60 overdue tasks: 50 listed, total 60).
- `OptimisticLockingIntegrationTest`: a stale screen gets 409 and the newer change is kept, requests without `version` are rejected with 400, removing a member increases the version, stale project edits, and two overlapping transactions on the same task (the second fails instead of overwriting).
- `EntityMappingTest`: saves and reloads every entity (generated ids and timestamps, enums stored as text, date-only due dates, the composite member key, email normalization). Its startup also runs Hibernate's schema validation.

The integration tests use a throwaway PostgreSQL container (Testcontainers), so they need Docker and are skipped when Docker isn't running. CI always runs them.

**Test and production databases are kept apart** (decision D-40):
- Surefire removes `SPRING_PROFILES_ACTIVE`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `JWT_SECRET` from the test JVM, so production settings in your shell are never seen by the tests.
- `TestDatabaseGuard` (registered for every Spring test in `src/test/resources/META-INF/spring.factories`) stops a test context that has the `prod` profile or a DataSource on any host other than this machine. `TestDatabaseGuardTest` checks that a Supabase URL is refused.
- Every integration test gets its own throwaway Testcontainers database, separate from the local Supabase dev database (port 54322) and from the Supabase cloud database. CI has no Supabase credentials at all.

Mockito is loaded as a JVM agent by surefire (see `pom.xml`), so tests don't print the self-attach warning.

## Error format
Every error uses the same JSON body:
```json
{ "timestamp": "...", "status": 400, "error": "Bad Request", "message": "Validation failed",
  "path": "/api/...", "fieldErrors": { "title": "must not be blank" } }
```
`fieldErrors` only appears on validation errors. `GlobalExceptionHandler` extends Spring's `ResponseEntityExceptionHandler`, so each error keeps its real status code:

| Status | When |
|---|---|
| 400 | Validation failure, malformed JSON, missing or mistyped parameter |
| 401 / 403 | No or invalid token / authenticated but not allowed (filter chain or `@PreAuthorize`) |
| 404 | Unknown route or `ResponseStatusException(NOT_FOUND)` |
| 405 / 415 | Wrong HTTP method (with an `Allow` header) / unsupported `Content-Type` |
| 409 etc. | Any `ResponseStatusException` keeps its status and reason |
| 409 | Also: a stale `version` or two overlapping changes to the same task or project (D-43) |
| 429 | Rate limit exceeded (`RateLimitFilter`), with a `Retry-After` header |
| 500 | Unexpected errors only. The client sees `"Unexpected error"` and the details go to the log |

## Security notes
- Secrets come from environment variables only. Never commit `.env`.
- Stateless: no sessions and no CSRF tokens. JWTs are sent in the `Authorization` header.
- Passwords are hashed with BCrypt (`PasswordEncoder` bean).
- CORS allows only `FRONTEND_ORIGIN`. A `*` wildcard is refused at startup. `Retry-After`, `X-RateLimit-Limit`, `X-RateLimit-Remaining` and `Location` are exposed to the frontend, and the rate limiter's own 429 carries the CORS headers too, so the browser shows it instead of hiding it (D-45).
- **Rate limiting** (`RateLimitFilter`, D-41): per client IP and per minute, 20 register/login requests and 300 other `/api` requests by default (`RATE_LIMIT_AUTH_PER_MINUTE`, `RATE_LIMIT_API_PER_MINUTE`, `RATE_LIMIT_ENABLED`). Over the limit the API answers 429 with `Retry-After`. It runs before Spring Security, so floods never reach JWT checks or BCrypt. `/api/health` and CORS preflights are not counted. The tests turn it off (`src/test/resources/application.properties`) except in the rate-limit tests.
- **Security headers** (D-42): `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: no-referrer`, plus Spring Security's `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Cache-Control: no-store`, and HSTS on HTTPS requests.
- **Client IP behind a proxy** (D-46): production uses Tomcat's `RemoteIpValve` (`forward-headers-strategy: native`), which trusts `X-Forwarded-For` only from internal proxy addresses and takes the address the proxy added, so a client can't fake its IP to get around the rate limit.
- **Remaining production concerns** (what's done, what must happen before deployment, and the risks accepted for V1) are listed in [docs/security-checklist.md](docs/security-checklist.md). Nothing is deployed until its "Before deployment" list is done.
- Supabase's public Data API can't reach the data: the `anon` and `authenticated` roles have no privileges on our tables, and RLS is enabled with no policies as a second layer (`V5`, decision D-14). The backend connects as the table owner and enforces authorization itself. Checked on the real Supabase project (see [test results](docs/test-results.md)).
- `.env.prod` holds the Supabase password locally and is ignored by git.
- Tests can't touch the production database (see [Tests](#tests), D-40).

Latest full build and test run: [docs/test-results.md](docs/test-results.md).

## Continuous integration
`.github/workflows/ci.yml` runs on every push and pull request to `develop` and `main`. It sets up JDK 21 (Temurin) with a Maven cache, then runs `./mvnw -B verify`, which compiles, runs every test including the Testcontainers one, and packages the jar. Surefire reports are uploaded as an artifact. A second job, **Postman collection (Newman)**, starts the app with the default `local` profile against a fresh PostgreSQL 17 service container on the CI runner and runs every request in `docs/postman` with Newman; its report and the app log are uploaded as an artifact. **CI never connects to Supabase:** no Supabase credentials exist in the repository or in GitHub secrets, and both jobs use throwaway databases that are deleted when the run ends.

## Git workflow
- `main` holds released phases. Never push or merge into it directly; the team lead merges `develop` → `main` after approval.
- Branch protection (enabled 2026-12-09, team lead review): `main` and `develop` accept changes only through pull requests with green CI. `main` also needs one approving review. Force-pushes and branch deletion are blocked, and the rules apply to admins too.
- `develop` is the integration branch. Every feature or fix gets its own branch from `develop` (`feature/...`, `fix/...`, `test/...`, `ci/...`), and a PR back into `develop` after review and a green CI run.
