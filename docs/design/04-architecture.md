# 4. Architecture

## System overview

```mermaid
flowchart LR
    user(["User's browser"])

    subgraph FE["task-manager-web (React + Vite)"]
        ui["Pages and components"]
        client["Typed API client<br/>(JWT kept in memory)"]
    end

    subgraph BE["task-manager-api (Spring Boot)"]
        sec["Security filter chain<br/>CORS · JWT check"]
        ctrl["Controllers<br/>(DTOs + validation)"]
        svc["Services<br/>(business rules, authorization,<br/>transactions)"]
        repo["Repositories<br/>(Spring Data JPA)"]
        ai["AI service (Phase 7)"]
    end

    db[("Supabase PostgreSQL<br/>schema by Flyway")]
    llm["LLM provider (Phase 7)"]

    user --> ui --> client
    client -- "HTTPS · JSON · Bearer JWT" --> sec --> ctrl --> svc --> repo
    repo -- "JDBC (credentials only on server)" --> db
    svc -.-> ai -. "minimal, authorized data" .-> llm
```

**The one rule:** the browser only ever talks to the Spring Boot API. It never receives database credentials and never connects to PostgreSQL or Supabase directly. AI requests (Phase 7) also go through the backend.

## Backend layers
| Package | Responsibility | Must not |
|---|---|---|
| `controller` | Map HTTP ↔ service calls; `@Valid` on request DTOs; choose status codes (201/204) | Contain business rules; return entities |
| `dto` | Request/response records with Bean Validation | Expose `password_hash` or JPA entities |
| `mapper` | Entity ↔ DTO conversion | Query the database |
| `service` | Business rules, permission checks, `@Transactional` for multi-step changes | Know about HTTP |
| `repository` | Spring Data JPA queries (parameterized) | Build SQL with string concatenation |
| `entity` | JPA mappings of the Flyway tables | Leave the backend |
| `security` | JWT creation/validation, current-user lookup, JSON 401/403 | Store tokens server-side |
| `config` | Security chain, CORS, beans | Hold secrets (env vars only) |
| `exception` | Domain exceptions → consistent `ApiError` body | Leak stack traces |

## Request flow: a member changes a task's status

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant F as JWT filter
    participant C as TaskController
    participant S as TaskService
    participant R as Repositories
    participant D as PostgreSQL

    B->>F: PATCH /api/tasks/{id}/status<br/>Authorization: Bearer JWT
    F->>F: Check signature + expiry
    alt token missing or invalid
        F-->>B: 401 ApiError
    end
    F->>C: authenticated user id
    C->>C: @Valid {status}
    C->>S: changeStatus(userId, taskId, status)
    S->>R: find task + project
    R->>D: SELECT ... WHERE id = ?
    alt task not found or user not a member
        S-->>B: 404 ApiError
    else project archived
        S-->>B: 409 ApiError
    else not owner and not assignee
        S-->>B: 403 ApiError
    else allowed
        S->>R: save(status, updated_at)
        R->>D: UPDATE tasks ...
        S-->>C: TaskResponse
        C-->>B: 200 JSON
    end
```

## Authorization model
Checks happen in the **service layer** on every request, in this order:

1. **Authenticated?** No valid JWT → **401** (security filter).
2. **Resource exists and the user is a member of its project?** No → **404**. Non-members can't tell the difference between "doesn't exist" and "not yours".
3. **Project archived and the request changes something?** → **409**.
4. **Allowed for this role?** Owner-only action by a member → **403**.

| Action | Owner | Assigned member | Other member | Non-member |
|---|---|---|---|---|
| View project, tasks, comments, dashboard | ✅ | ✅ | ✅ | 404 |
| Edit / archive / restore project | ✅ | 403 | 403 | 404 |
| Add / remove members | ✅ | 403 | 403 | 404 |
| Create / edit / assign / delete task | ✅ | 403 | 403 | 404 |
| Change task status | ✅ | ✅ | 403 | 404 |
| Add comment | ✅ | ✅ | ✅ | 404 |
| Edit / delete a comment | Own only (403) | Own only (403) | Own only (403) | 404 |

The full table, for every endpoint with its messages, special cases, what the screens show and where each rule is tested, is in [10-permissions.md](10-permissions.md).

Supabase Row Level Security is **not** used for this authorization (spec: don't rely on RLS alone). RLS is enabled with no policies only to block Supabase's public Data API.

## Authentication
- `POST /api/auth/login` checks the BCrypt hash and returns a signed JWT (HS256, secret from `JWT_SECRET`, 60-minute expiry, subject = user id, issuer `task-manager-api`). The token carries no other personal data.
- Validation uses Spring Security's OAuth2 resource-server support (Nimbus), not a hand-written filter: signature, algorithm (HS256 only), issuer, `exp` and `sub` are checked on every request. Any failure is a JSON 401 with `WWW-Authenticate: Bearer`.
- An unknown email and a wrong password get the same 401 ("Invalid email or password"), and both run one BCrypt check, so neither the message nor the response time reveals which emails are registered.
- The Bearer header is ignored on `/api/auth/**`, so a stale token left in the browser can't turn a valid login into a 401.
- The frontend keeps the token in memory only: React context for the UI, plus `api/tokenStore` for the API client, which `signIn`/`signOut` update synchronously. Every request sends `Authorization: Bearer <token>`.
- No refresh token in V1: when the token expires or the page reloads, the user logs in again.
- The backend is stateless: no sessions, no CSRF tokens (no cookies are used).

## Transactions
| Operation | Steps in one transaction |
|---|---|
| Create project | Insert project + insert owner membership |
| Remove member | Delete membership + set `assignee_id = NULL` on their tasks in that project |
| Delete task | Delete comments + delete task |

## Environments
| Environment | Frontend | API | Database |
|---|---|---|---|
| Local development | `npm run dev` on :5173 | `mvnw spring-boot:run` (:8080, or :8081 on the dev laptop) | Local Supabase (`npx supabase start`): PostgreSQL 17 on :54322, Studio on :54323 |
| Automated tests | Vitest + jsdom | JUnit + Mockito; Testcontainers | Throwaway PostgreSQL container per test run |
| Test deployment (Phase 6) | Static build behind HTTPS | Docker image behind HTTPS | Supabase test project |

Production deployment needs explicit approval (spec section 18).

## Configuration and secrets
The API has two Spring profiles. `local` is the default and uses the project's local Supabase database. `prod` uses Supabase and is selected with `SPRING_PROFILES_ACTIVE=prod`.

| Variable | Used by | Profile | Example |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | API | all | unset (= `local`) or `prod` |
| `LOCAL_DB_URL`, `LOCAL_DB_USERNAME`, `LOCAL_DB_PASSWORD` | API | local (optional) | default `jdbc:postgresql://localhost:54322/postgres`, `postgres`/`postgres` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | API | prod (**required**) | Supabase JDBC connection |
| `DB_POOL_SIZE` | API | prod (optional) | `5` |
| `JWT_SECRET` | API | prod (**required**) | base64 of 32+ random bytes (`openssl rand -base64 32`); startup fails if missing or too short |
| `LOCAL_JWT_SECRET` | API | local (optional) | a development-only default is built in |
| `JWT_EXPIRATION_MINUTES` | API | all (optional) | `60` |
| `FRONTEND_ORIGIN` | API (CORS) | local optional, prod **required** | `http://localhost:5173` |
| `PORT` | API | all | `8080` |
| `VITE_API_URL` | Frontend | - | `http://localhost:8080` |

Real values live in environment variables or git-ignored `.env` files; only `.env.example` files are committed.
