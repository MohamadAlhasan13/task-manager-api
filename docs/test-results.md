# Build and test results

Newest first. Each Phase 2 branch adds its results here.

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
