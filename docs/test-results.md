# Build and test results

Newest first. Each phase adds its results here.

# Phase 4 summary (integration)

Date: 2026-12-13. Phase 4 connected the frontend to this API. Most of the work is in the frontend repo; its [Phase 4 report](https://github.com/MohamadAlhasan13/task-manager-web/blob/develop/docs/test-results.md) has the full story: the screen-by-screen check against the real API, the end-to-end tests, axe-core, and the problems found.

**What changed here:** documentation only. No API code changed in Phase 4. Walking every screen against the API, and the end-to-end tests, found no backend bugs.

| Branch / PR | What it added |
|---|---|
| `docs/run-with-frontend` (#31) | README: running with the frontend and its demo data, PowerShell port syntax, starting over; schema table up to V7; Postman counts (90 requests, 6 folders) |
| `docs/permissions-table` (#32) | [docs/design/10-permissions.md](design/10-permissions.md): every endpoint, role, message and special case, what the screens show, and which tests cover each rule |
| `docs/phase4-report` | This section, README status, decisions D-49 (how the e2e tests use this API) and D-50 (which API branch the frontend's CI uses; merge this repo's release PR first) |

## Results on `develop`
| Check | Result |
|---|---|
| `./mvnw -B -ntp clean verify` (unit and integration tests, Testcontainers PostgreSQL) | **239 passed**, 0 failed, 0 skipped |
| Postman collection, Newman in CI | **90 requests, 175 assertions, 0 failures** |
| Frontend end-to-end tests against this API (frontend CI, builds this repo's `develop`) | **11 passed**, axe-core 0 violations |
| CI on `develop` | Build and test ✅, Newman ✅ |

# Team lead review follow-ups (after Phase 3)

Date: 2026-12-12. Each item on its own branch from `develop`, merged through a PR with green CI.

| Item | Branch / PR |
|---|---|
| CI survives a failed Maven wrapper download | `fix/ci-maven-download` (#24) |
| `version` required on every optimistic-locking change (D-44) | `feature/require-version` (#25) |
| CORS for the rate limit headers and the 429 (D-45) | `fix/cors-rate-limit-headers` (#26) |
| Production security concerns documented, client IP spoofing fixed (D-46) | `security/production-hardening` (#27) |
| Team lead answers: restore archived projects, no ownership transfer, JWT 60 minutes (D-47) | `feature/unarchive-project` (#29) |
| Team lead answer: authors edit and delete their own comments, V7 migration (D-48) | `feature/edit-delete-comments` (#30) |

# Team lead review follow-ups (after Phase 2 approval)

Date: 2026-12-09. Each item on its own branch from `develop`, merged through a PR with green CI.

| Review item | Branch / PR | Tests | Evidence |
|---|---|---|---|
| README still said Phase 1; CI Postman runs use local PostgreSQL | `docs/readme-phase2-status` (#17) | docs only | – |
| Test database isolated from production | `test/isolate-test-database` (#18) | 192 total, guard test 4 | The guard stops a test that has the `prod` profile |
| Rate limiting and production security | `feature/rate-limiting-security` (#19) | 203 total | `docs/evidence/phase2-rate-limit-check.txt` (Newman 123/123, 429 from the 21st login) |
| Optimistic locking evaluation | `docs/optimistic-locking-evaluation` (#20) | docs only | `docs/design/09-optimistic-locking.md` |
| Optimistic locking implemented | `feature/optimistic-locking` | **215 total, 0 failures, 0 skipped** | `docs/evidence/phase2-optimistic-locking-newman.txt` (Newman 74 requests, 145/145) |

**Optimistic locking checks:**
- New: `OptimisticLockingIntegrationTest` (5), plus version tests in `TaskServiceTest` (3), `ProjectServiceTest` (1), `TaskControllerTest` (1), `GlobalExceptionHandlerTest` (1) and `SchemaMigrationTest` (1).
- Mutation checks:
  - Without `@Version` on `Task`: 3 integration tests fail.
  - Ignoring the client's `version`: 3 tests fail.
  - The member-removal query no longer increasing `version`: 1 test fails.
- V6 was applied in place to the existing local database (V5 → V6) without problems.

# Phase 2 summary (backend)

All Phase 2 branches were developed from `develop` and merged through reviewed PRs with green CI:

| Requirement | Branch / PR | Endpoints or result | Tests | Evidence |
|---|---|---|---|---|
| Database migrations | `feature/db-schema` (#9) | Flyway V1–V5: users, projects, members, tasks, comments, RLS | `SchemaMigrationTest` 19, `EntityMappingTest` 8 | Applied on local Docker and on Supabase |
| Authentication (FR-01–03) | `feature/auth` (#10) | `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/users/me` | 41 new (unit, web, integration) | Postman 28/28 |
| Authorization + projects and members (FR-04, FR-05) | `feature/projects` (#11) | `/api/projects`, `/api/projects/{id}/members`; 404 → 409 → 403 | 37 new | Postman 68/68 |
| Tasks, status, priority, search (FR-06–09) | `feature/tasks` (#12) | `/api/projects/{id}/tasks`, `/api/tasks/{id}`, `/status` | 31 new | Postman 99/99 |
| Comments and dashboard (FR-10, FR-11) | `feature/comments-dashboard` (#13) | `/api/tasks/{id}/comments`, `/api/projects/{id}/dashboard` | 19 new | Postman 123/123 |
| Supabase connection + Postman verification | `feature/supabase-postman` | `prod` profile on Supabase, `run-prod.ps1`, Newman in CI (local PostgreSQL) | 188 total + Newman job | Newman 123/123, once manually on Supabase and on every CI run on local PostgreSQL |

# Phase 2: Supabase connection and Postman (`feature/supabase-postman`)

Date: 2026-12-06 · Branch: `feature/supabase-postman` from `develop` @ `ab615b2`. Same environment as below. No application code changed in this branch; `./mvnw clean verify` stays at **188 tests, 0 failures, 0 skipped**.

## Running against Supabase
Supabase project `task-manager` (Free plan, region ap-southeast-1), connected through the session pooler with `.\scripts\run-prod.ps1` (`SPRING_PROFILES_ACTIVE=prod`).

| Check | Result |
|---|---|
| First start on the empty Supabase database | Flyway: "Successfully applied 5 migrations to schema "public", now at version v5"; Hibernate validation passed; app started |
| `flyway_schema_history` on Supabase | V1–V5, all `success = t` |
| Row-level security | Enabled on `users`, `projects`, `project_members`, `tasks`, `comments`, with 0 policies |
| Data API roles (`anon`, `authenticated`) | No SELECT or INSERT privilege on any table, `flyway_schema_history` included; `SET ROLE anon; SELECT ... FROM users` → "permission denied" |
| Tables owner | `postgres` (the role the API connects as; RLS doesn't restrict the owner) |
| Data written by the Postman run | 3 users, 2 projects, 2 tasks, 2 comments; every `password_hash` is a BCrypt hash |
| CORS | Preflight from `http://localhost:5173` → 200; from another origin → 403 |
| Secrets | The database password and JWTs don't appear in the app log or the Newman output |
| `run-prod.ps1` | Missing values → clear error; the Supabase `postgresql://` URI is converted to JDBC |

## Postman against Supabase
Newman run of the full collection (`docs/postman/task-manager-api.postman_collection.json`, 64 requests, 5 folders) with `docs/postman/local.postman_environment.json`, against the API running on Supabase: **123 assertions passed, 0 failed**. Average response time 1.4 s because the database is in Singapore (decision D-38). Full output: [evidence/phase2-supabase-newman-run.txt](evidence/phase2-supabase-newman-run.txt).

## CI
New job **Postman collection (Newman)**: builds the jar, starts it with the `local` profile against a throwaway PostgreSQL 17 service container on the runner, and runs the whole collection with Newman. It does **not** use Supabase; the Supabase run above was a one-off manual check. Locally the same command passed 123/123 against Docker PostgreSQL.

# Phase 2: comments and dashboard (`feature/comments-dashboard`)

Date: 2026-12-06 · Branch: `feature/comments-dashboard` from `develop` @ `1bd4725`. Same environment as below.

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS** in 1 min 9 s.

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `CommentDashboardIntegrationTest` *(new)* | Integration, real HTTP + PostgreSQL container | 6 | ✅ |
| `CommentAndDashboardControllerTest` *(new)* | Web slice | 6 | ✅ |
| `CommentServiceTest` *(new)* | Unit (Mockito) | 4 | ✅ |
| `DashboardServiceTest` *(new)* | Unit (Mockito) | 3 | ✅ |
| Earlier tests (unchanged) | | 169 | ✅ |
| **Total** | | **188** | **0 failures, 0 errors, 0 skipped** |

**Check that the tests catch regressions:** with the archived-project check on new comments removed on purpose, `CommentServiceTest.anArchivedProjectsTaskCantGetNewComments` and `CommentDashboardIntegrationTest.commentsOfAnArchivedProjectAreReadOnly` failed. The check was restored and both passed again.

## Postman
Collection `docs/postman/task-manager-api.postman_collection.json` (five folders, 64 requests, the new one "Comments & Dashboard"), run in the Postman Collection Runner against `http://localhost:8081` on the local Docker database: **123 tests passed, 0 failed, 0 errors**.

The new folder checks: member and owner comment (201, trimmed, with author), oldest first, blank comment (400), outsider (404), the member's dashboard (counts `{ TODO: 2, IN_PROGRESS: 0, DONE: 0 }`, one overdue task, my tasks), the owner's dashboard (no tasks of mine), outsider dashboard (404), then after archiving: new comment (409), comments and dashboard still readable.

![Postman run: 123 tests passed](evidence/phase2-comments-dashboard-postman-run.jpg)

# Phase 2: tasks (`feature/tasks`)

Date: 2026-12-06 · Branch: `feature/tasks` from `develop` @ `249fa17`. Same environment as below.

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS** in 1 min 3 s.

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `TaskFlowIntegrationTest` *(new)* | Integration, real HTTP + PostgreSQL container | 11 | ✅ |
| `TaskControllerTest` *(new)* | Web slice | 10 | ✅ |
| `TaskServiceTest` *(new)* | Unit (Mockito) | 10 | ✅ |
| Earlier tests (unchanged) | | 138 | ✅ |
| **Total** | | **169** | **0 failures, 0 errors, 0 skipped** |

**Check that the tests catch regressions:** with the "owner or assignee" status rule turned off on purpose, `TaskServiceTest.onlyTheOwnerEditsOrDeletesButTheAssigneeMayChangeTheStatus` and `TaskFlowIntegrationTest.bobMovesHisOwnTaskButCantEditItOrTouchOthers` failed. The rule was restored and both passed again.

## Postman
Collection `docs/postman/task-manager-api.postman_collection.json` (folders "Health and security", "Auth", "Projects & Members" and the new "Tasks", 51 requests), run in the Postman Collection Runner against `http://localhost:8081` on the local Docker database: **99 tests passed, 0 failed, 0 errors**.

The new folder creates a project, adds the member, then checks: a task for the member due yesterday (201, overdue), an unassigned task with defaults, a non-member assignee (400), the member changing their own task's status (200) but not its title (403) or another task's status (403), the outsider (404), search with filters, `assigneeId=none`, sorting by due date with paging, an unknown sort field (400), clearing assignee and due date with `null`, DONE is not overdue, delete (204) and the deleted task (404).

![Postman run: 99 tests passed](evidence/phase2-tasks-postman-run.jpg)

# Phase 2: projects and members (`feature/projects`)

Date: 2026-12-06 · Branch: `feature/projects` from `develop` @ `391cad4`. Same environment as below.

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS.**

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `ProjectFlowIntegrationTest` *(new)* | Integration, real HTTP + PostgreSQL container | 10 | ✅ |
| `ProjectControllerTest` *(new)* | Web slice | 7 | ✅ |
| `MemberControllerTest` *(new)* | Web slice | 5 | ✅ |
| `ProjectAccessTest` *(new)* | Unit (Mockito) | 4 | ✅ |
| `ProjectServiceTest` *(new)* | Unit (Mockito) | 5 | ✅ |
| `MemberServiceTest` *(new)* | Unit (Mockito) | 6 | ✅ |
| Phase 1, schema and auth tests (unchanged) | | 101 | ✅ |
| **Total** | | **138** | **0 failures, 0 errors, 0 skipped** |

**Check that the tests catch regressions:** with the call that unassigns the removed member's tasks taken out on purpose, 2 tests failed. The call was restored and both passed again.

## Postman
Collection `docs/postman/task-manager-api.postman_collection.json` (folders "Health and security", "Auth" and the new "Projects & Members", 34 requests), run in the Postman Collection Runner against `http://localhost:8081` on the local Docker database: **68 tests passed, 0 failed, 0 errors**.

The new folder checks, as owner, member and outsider: create (201 + `Location`), list with role and member count, add a member by email (201), add again (409), unknown email (404), member can view and list members (owner first) but not edit (403), outsider gets 404, partial edit keeps the description, owner can't remove themselves (409), remove the member (204) who then gets 404, archive (200), archive again (409), edit after archiving (409), and the archived project is still readable.

![Postman run: 68 tests passed](evidence/phase2-projects-postman-run.jpg)

# Phase 2: authentication (`feature/auth`)

Date: 2026-12-06 · Branch: `feature/auth` from `develop` @ `a5e281d`. Same environment as below.

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS.**

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `AuthFlowIntegrationTest` *(new)* | Integration, real HTTP + PostgreSQL container | 8 | ✅ |
| `AuthControllerTest` *(new)* | Web slice | 12 | ✅ |
| `AuthServiceTest` *(new)* | Unit (Mockito) | 8 | ✅ |
| `JwtServiceTest` *(new)* | Unit | 7 | ✅ |
| `JwtConfigTest` *(new)* | Unit + context runner | 3 | ✅ |
| `CurrentUserTest` *(new)* | Unit | 3 | ✅ |
| `ConfigurationProfilesTest` | Config (YAML), now also JWT settings | 3 | ✅ |
| `SchemaMigrationTest` | Integration, plain SQL | 19 | ✅ |
| `EntityMappingTest` | `@DataJpaTest` | 8 | ✅ |
| `HealthControllerTest` | Web slice | 9 | ✅ |
| `GlobalExceptionHandlerTest` | Web slice | 14 | ✅ |
| `JsonSecurityErrorHandlerTest` | Unit | 2 | ✅ |
| `TaskManagerApiApplicationTests` | Integration | 4 | ✅ |
| `UtcTimeZoneTest` | Unit | 1 | ✅ |
| **Total** | | **101** | **0 failures, 0 errors, 0 skipped** |

**Check that the tests catch regressions:** with the stale-token rule (D-20) removed on purpose, `AuthControllerTest.aStaleTokenDoesNotBlockLogin` and `AuthFlowIntegrationTest.loginStillWorksWhenTheBrowserSendsAStaleToken` failed. The rule was restored and both passed again.

## Manual checks (local Docker database, `java -jar` with `PORT=8081`)
| Check | Result |
|---|---|
| Register a new user | 201 `{ id, name, email, createdAt }`, no password data |
| Register the same email again | 409 "Email is already registered" |
| Login with a wrong password | 401 "Invalid email or password" |
| Login | 200 `{ accessToken, tokenType: "Bearer", expiresIn: 3600, user }` |
| `GET /api/users/me` with the token | 200, same user |
| `GET /api/users/me` without a token | 401 JSON, `WWW-Authenticate: Bearer` |
| Application log | Contains no password or password hash |
| `SPRING_PROFILES_ACTIVE=prod` with an empty `JWT_SECRET` | Startup fails: "app.jwt.secret (JWT_SECRET) is not set" |
| `SPRING_PROFILES_ACTIVE=prod` with a 5-byte `JWT_SECRET` | Startup fails: "must be at least 32 bytes, but is 5" |

## Postman
Collection `docs/postman/task-manager-api.postman_collection.json` (folders "Health and security" and "Auth", 11 requests), run in the Postman Collection Runner against `http://localhost:8081`: **28 tests passed, 0 failed, 0 errors**.

![Postman run: 28 tests passed](evidence/phase2-auth-postman-run.jpg)

# Phase 2: database schema (`feature/db-schema`)

Date: 2026-12-06 · Branch: `feature/db-schema` from `develop` @ `f4b95a8`. Same environment as below (Windows 11, JDK 25 compiling for release 21, Docker 29.8.2, `postgres:17-alpine`).

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS** in 35 s.

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `SchemaMigrationTest` *(new)* | Integration, plain SQL on PostgreSQL container | 19 | ✅ |
| `EntityMappingTest` *(new)* | `@DataJpaTest` on PostgreSQL container | 8 | ✅ |
| `ConfigurationProfilesTest` | Config (YAML) | 3 | ✅ |
| `HealthControllerTest` | Web slice | 9 | ✅ |
| `GlobalExceptionHandlerTest` | Web slice | 14 | ✅ |
| `JsonSecurityErrorHandlerTest` | Unit | 2 | ✅ |
| `TaskManagerApiApplicationTests` | Integration, real HTTP + PostgreSQL container | 4 | ✅ |
| `UtcTimeZoneTest` | Unit | 1 | ✅ |
| **Total** | | **60** | **0 failures, 0 errors, 0 skipped** |

The first run had 1 failure: `namesTitlesAndBodiesMustNotBeBlank` showed that `CHECK (length(btrim(body)) > 0)` accepts a comment made of tabs, because `btrim()` only removes spaces. The checks were changed to `body ~ '\S'` before any migration reached a shared database (decision D-16).

## Manual check: local Docker database
| Check | Result |
|---|---|
| `docker compose up -d`, then `PORT=8081 java -jar target/task-manager-api-0.0.1-SNAPSHOT.jar` | Flyway: "Successfully applied 5 migrations to schema "public", now at version v5". Hibernate validation passed; app started in 7 s |
| `flyway_schema_history` | V1-V5, all `success = t` |
| Tables (`\dt`) | `users`, `projects`, `project_members`, `tasks`, `comments`, `flyway_schema_history` |
| `GET /api/health` | 200 `{"status":"UP"}` |

# Phase 1 review fixes

Date: 2026-12-05 · Branch: `develop` @ `c09d76a` · Frontend repo: `task-manager-web` `develop` @ `42eeabf`

## Environment
| | Local | CI (GitHub Actions) |
|---|---|---|
| OS | Windows 11 | ubuntu-latest |
| Java | JDK 25.0.5 (compiles for release 21) | Temurin 21 |
| Maven | 3.10.2 via `mvnw` | 3.10.2 via `mvnw` |
| Docker | 29.8.2 (Testcontainers `postgres:17-alpine`) | runner Docker |
| Node / npm | 24.11.1 / 11.6.2 | 22 LTS |

## Backend: `./mvnw -B -ntp clean verify`
**BUILD SUCCESS** in 1 min 12 s. Jar: `target/task-manager-api-0.0.1-SNAPSHOT.jar`

| Test class | Kind | Tests | Result |
|---|---|---|---|
| `ConfigurationProfilesTest` | Config (YAML) | 3 | ✅ |
| `HealthControllerTest` | Web slice (security, CORS) | 9 | ✅ |
| `GlobalExceptionHandlerTest` | Web slice (error statuses) | 14 | ✅ |
| `JsonSecurityErrorHandlerTest` | Unit | 2 | ✅ |
| `TaskManagerApiApplicationTests` | Integration, real HTTP + PostgreSQL container | 4 | ✅ |
| `UtcTimeZoneTest` | Unit | 1 | ✅ |
| **Total** | | **33** | **0 failures, 0 errors, 0 skipped** |

## Frontend: `npm ci && npm run lint && npm run build && npm test`
| Step | Result |
|---|---|
| `npm ci` | OK, `npm audit --omit=dev`: 0 vulnerabilities |
| `npm run lint` (oxlint) | 0 warnings, 0 errors |
| `npm run build` (`tsc -b` strict + Vite) | OK, JS 263 kB (83.5 kB gzip) |
| `npm test` (Vitest) | **22 passed** in 3 files: `App.test.tsx` 5, `api/client.test.ts` 7, `auth/AuthProvider.test.tsx` 10 |

## CI
Both repositories run `.github/workflows/ci.yml` on every push and PR to `develop` and `main`. All runs for the review-fix PRs were green. On the Linux runner the Testcontainers test also runs, with 0 skipped.

## Manual checks
| Check | Result |
|---|---|
| `spring-boot:run` with no DB variables (machine-wide `DB_PASSWORD` still set) | Profile `local`, connects to `localhost:5433`, no generated-password log |
| `SPRING_PROFILES_ACTIVE=prod` with no `DB_URL` (`java -jar`) | Startup fails at once (`'url' must start with "jdbc"`) and never falls back to localhost |
| `GET /api/health` | 200 `{"status":"UP"}` |
| `GET /api/projects` (no token) | 401 `ApiError` JSON |
| `POST /api/auth/login` (public, not implemented yet) | 404 `ApiError` JSON, not 401 or 500 |
| Browser: open `/projects` while signed out | Redirects to `/login`, which shows "API connected" (frontend → API on 8081) |
| Token timing regression tests with the old `useEffect` code restored | 2 of 3 fail (bug reproduced). With the fix: all pass |

## Review items → PRs
| Review item | Backend PR | Frontend PR |
|---|---|---|
| Git workflow (`develop`, PRs for existing branches) | #1 | #1 |
| DB config / env inconsistencies, local vs prod | #2 | — |
| Exception handling keeps status codes | #3 | — |
| Review and improve existing tests | #4 | — |
| `.env` rules in `.gitignore` | — | #2 |
| Auth token timing | — | #3 |
| Auth test coverage | — | #4 |
| GitHub Actions CI | #5 | #5 |
| Minor code quality and docs match the code | #6 | #6 |
| Build/test results documented | this document | — |
