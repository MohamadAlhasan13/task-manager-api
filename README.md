# Task Manager API

Spring Boot REST API for the Task Management System training project.

**Status:** Phase 1 starter. It has the project structure, security setup, error format and a health endpoint. There are no business features yet.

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
| `security` | JWT (Phase 2), 401/403 JSON responses |
| `config` | Security filter chain, CORS, beans |
| `exception` | `ApiError` and the global exception handler |

Migrations live in `src/main/resources/db/migration` (`V1__...sql`, `V2__...sql`).

## Running locally
1. Get a database: either a Supabase project, or local Postgres with `docker compose up -d`.
2. Set the environment variables listed in `.env.example`. The defaults match the local docker-compose database.
3. Start the API:
   ```
   ./mvnw spring-boot:run
   ```
4. Check it: `GET http://localhost:8080/api/health` returns `{"status":"UP",...}`. Any other `/api/**` URL returns 401 with a JSON error.

## Tests
```
./mvnw test
```
- `HealthControllerTest`: web-layer test (security rules, CORS, error format). No database needed.
- `TaskManagerApiApplicationTests`: starts the full app against a throwaway Postgres container. Requires Docker and is skipped when Docker isn't running.

## Error format
Every error uses the same JSON body:
```json
{ "timestamp": "...", "status": 400, "error": "Bad Request", "message": "Validation failed",
  "path": "/api/...", "fieldErrors": { "title": "must not be blank" } }
```

## Security notes
- Secrets come from environment variables only. Never commit `.env`.
- Stateless: no sessions and no CSRF tokens. JWTs are sent in the `Authorization` header (Phase 2).
- Passwords are hashed with BCrypt (`PasswordEncoder` bean).
- CORS allows only `FRONTEND_ORIGIN`.
- In Supabase, enable RLS with no policies on the app tables so the public Data API can't read them. The backend connects as the database owner and enforces authorization itself.
