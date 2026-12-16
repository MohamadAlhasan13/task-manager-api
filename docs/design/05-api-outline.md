# 5. API Outline

Base URL: `/api`. All bodies are JSON. All endpoints except register, login and health need `Authorization: Bearer <token>`.
The full request/response examples will live in the Postman collection (`docs/postman/`), extended in Phase 2.

## Conventions
| Topic | Rule |
|---|---|
| IDs | UUID strings |
| Timestamps | ISO-8601 UTC, e.g. `2026-12-04T12:30:00Z` |
| Dates | `YYYY-MM-DD` (due dates) |
| Enums | `status`: `TODO`, `IN_PROGRESS`, `DONE` · `priority`: `LOW`, `MEDIUM`, `HIGH` |
| Partial updates | `PATCH` changes only the fields present in the body |
| Pagination | `?page=0&size=20` (size max 100). Response: `{ content, page, size, totalElements, totalPages }` |
| Sorting | `?sort=createdAt,desc` (default) · `createdAt,asc` · `dueDate,asc` · `dueDate,desc` |

## Status codes
| Code | When |
|---|---|
| 200 | Successful read or update |
| 201 | Created (register, project, member, task, comment) |
| 204 | Deleted (task, member) |
| 400 | Validation failed (body has `fieldErrors`), malformed JSON, missing or mistyped parameter |
| 401 | No token, invalid token, expired token, or wrong login credentials. Token errors include `WWW-Authenticate: Bearer` |
| 403 | Logged-in member trying an action their role doesn't allow |
| 404 | Doesn't exist **or** the user isn't a member of its project |
| 409 | Conflict: duplicate email, already a member, owner removing self, change to an archived project |
| 405 | HTTP method not supported by the endpoint (`Allow` header lists the valid ones) |
| 415 | Request body isn't `application/json` |
| 429 | Too many requests from one client IP (rate limit, D-41). Has a `Retry-After` header in seconds. Every limited response also has `X-RateLimit-Limit` and `X-RateLimit-Remaining`; all three are readable from the browser (CORS `Expose-Headers`, D-45) |
| 500 | Unexpected server error only. Message is always `"Unexpected error"`; details go to the server log |

## Error body (all errors)
Produced by `GlobalExceptionHandler` (MVC errors) and `JsonSecurityErrorHandler` (401/403 from the security filters). `fieldErrors` is only present on validation errors.
```json
{
  "timestamp": "2026-12-04T12:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/projects/7c0.../tasks",
  "fieldErrors": { "title": "must not be blank" }
}
```

## Endpoints

### Auth and users
| Method | Path | Who | Request | Success | Errors |
|---|---|---|---|---|---|
| POST | `/api/auth/register` | Anyone | `{ name, email, password }` | **201** `UserResponse` | 400, 409 email taken |
| POST | `/api/auth/login` | Anyone | `{ email, password }` | **200** `{ accessToken, tokenType: "Bearer", expiresIn, user: UserResponse }` | 400, 401 |
| GET | `/api/users/me` | Logged in | – | **200** `UserResponse` | 401 |

`UserResponse` = `{ id, name, email, createdAt }` (never the password hash).

### Projects
| Method | Path | Who | Request | Success | Errors |
|---|---|---|---|---|---|
| GET | `/api/projects` | Logged in | `?archived=false` (optional filter) | **200** `ProjectSummary[]` (only my projects) | 401 |
| POST | `/api/projects` | Logged in | `{ name, description? }` | **201** `ProjectResponse` | 400 |
| GET | `/api/projects/{id}` | Member | – | **200** `ProjectResponse` | 404 |
| PATCH | `/api/projects/{id}` | Owner | `{ name?, description?, version }` | **200** `ProjectResponse` | 400, 403, 404, 409 archived or stale `version` |
| POST | `/api/projects/{id}/archive` | Owner | – | **200** `ProjectResponse` (`archived: true`) | 403, 404, 409 already archived |
| POST | `/api/projects/{id}/unarchive` | Owner | – | **200** `ProjectResponse` (`archived: false`) | 403, 404, 409 not archived |

`ProjectSummary` = `{ id, name, archived, myRole: "OWNER" | "MEMBER", memberCount }`
`ProjectResponse` = `{ id, name, description, archived, owner: UserSummary, myRole, createdAt, updatedAt, version }`
`UserSummary` = `{ id, name, email }`

### Members
| Method | Path | Who | Request | Success | Errors |
|---|---|---|---|---|---|
| GET | `/api/projects/{id}/members` | Member | – | **200** `MemberResponse[]` | 404 |
| POST | `/api/projects/{id}/members` | Owner | `{ email }` | **201** `MemberResponse` | 400, 403, 404 project or user, 409 already member / archived |
| DELETE | `/api/projects/{id}/members/{userId}` | Owner | – | **204** (their tasks become unassigned) | 403, 404, 409 owner removing self / archived |

`MemberResponse` = `{ userId, name, email, owner: boolean, joinedAt }`

### Tasks
| Method | Path | Who | Request | Success | Errors |
|---|---|---|---|---|---|
| GET | `/api/projects/{id}/tasks` | Member | Query below | **200** `PageResponse<TaskResponse>` | 400 bad filter, 404 |
| POST | `/api/projects/{id}/tasks` | Owner | `{ title, description?, assigneeId?, priority?, dueDate? }` | **201** `TaskResponse` (status `TODO`) | 400 (incl. assignee not a member), 403, 404, 409 archived |
| GET | `/api/tasks/{id}` | Member | – | **200** `TaskResponse` | 404 |
| PATCH | `/api/tasks/{id}` | Owner | any of `{ title, description, assigneeId, priority, dueDate }`, plus the required `version`; `null` clears optional fields | **200** `TaskResponse` | 400, 403, 404, 409 archived or stale `version` |
| DELETE | `/api/tasks/{id}` | Owner | – | **204** (comments deleted too) | 403, 404, 409 archived |
| PATCH | `/api/tasks/{id}/status` | Owner or assignee | `{ status, version }` | **200** `TaskResponse` | 400, 403, 404, 409 archived or stale `version` |

**Task list query parameters**
| Param | Example | Meaning |
|---|---|---|
| `q` | `q=login` | Title contains text (case-insensitive) |
| `status` | `status=TODO` | Filter by status |
| `priority` | `priority=HIGH` | Filter by priority |
| `assigneeId` | `assigneeId=<uuid>` or `assigneeId=none` | Filter by assignee, or unassigned |
| `page`, `size` | `page=0&size=20` | Pagination (page from 0, size 1–100, default 20) |
| `sort` | `sort=dueDate,asc` | `createdAt` or `dueDate`, `asc`/`desc`; tasks without due date last |

`PageResponse<T>` = `{ content: T[], page, size, totalElements, totalPages }`
`TaskResponse` = `{ id, projectId, title, description, status, priority, dueDate, assignee: UserSummary | null, overdue: boolean, createdAt, updatedAt, version }`

**Optimistic locking (D-43, D-44).** Tasks and projects have a `version` number that starts at 0 and goes up by 1 on every change. The client keeps the `version` from the last response and sends it back in `PATCH /api/tasks/{id}`, `PATCH /api/tasks/{id}/status` and `PATCH /api/projects/{id}`. If someone else changed the item in the meantime, the API answers **409** with "This task was changed by someone else. Reload it and try again." (or "This project ...") and changes nothing; the client should reload and let the user try again. `version` is required (D-44): leaving it out is a 400 with `fieldErrors.version` "must not be null", and so is a negative value. There is no "last write wins" path. Two requests that overlap on the server are also caught: the second gets 409 "This item was changed by someone else. Reload it and try again." 

### Comments
| Method | Path | Who | Request | Success | Errors |
|---|---|---|---|---|---|
| GET | `/api/tasks/{id}/comments` | Member | – | **200** `CommentResponse[]` (oldest first) | 404 |
| POST | `/api/tasks/{id}/comments` | Member | `{ body }` | **201** `CommentResponse` | 400, 404, 409 archived |
| PATCH | `/api/tasks/{id}/comments/{commentId}` | Author | `{ body, version }` | **200** `CommentResponse` | 400, 403 not the author, 404 task or comment, 409 archived or stale `version` |
| DELETE | `/api/tasks/{id}/comments/{commentId}` | Author | – | **204** | 403 not the author, 404 task or comment, 409 archived |

`CommentResponse` = `{ id, body, author: UserSummary, createdAt, editedAt, version }` (`editedAt` is null until the author edits it)

### Dashboard
| Method | Path | Who | Success | Errors |
|---|---|---|---|---|
| GET | `/api/projects/{id}/dashboard` | Member | **200** `DashboardResponse` | 404 |

```json
{
  "projectId": "7c0...",
  "statusCounts": { "TODO": 4, "IN_PROGRESS": 2, "DONE": 7 },
  "overdueCount": 3,
  "overdueTasks": [ /* TaskResponse, due date before today (UTC) and not DONE; oldest due date first; at most 50 */ ],
  "myTaskCount": 2,
  "myTasks": [ /* TaskResponse assigned to the current user, not DONE; soonest due date first, no due date last; at most 50 */ ]
}
```

### Health
| Method | Path | Who | Success |
|---|---|---|---|
| GET | `/api/health` | Anyone | **200** `{ status: "UP", timestamp }` (already built) |

## Validation rules
| Field | Rule |
|---|---|
| `name` (user) | Required, 1–100 chars, not blank |
| `email` | Required, valid email, max 254; trimmed and lowercased |
| `password` | Required, 8–72 chars (BCrypt's limit is 72 bytes) |
| `name` (project) | Required, 1–100, not blank |
| `description` (project) | Optional, max 2000 |
| `title` (task) | Required, 1–200, not blank |
| `description` (task) | Optional, max 5000 |
| `dueDate` | Optional, `YYYY-MM-DD`. Past dates allowed (needed to record overdue work) |
| `body` (comment) | Required, 1–2000, not blank |

## Mapping to requirements
| FR | Endpoints |
|---|---|
| FR-01, FR-02, FR-03 | `/auth/register`, `/auth/login`, `/users/me` |
| FR-04 | `/projects`, `/projects/{id}`, `/projects/{id}/archive`, `/projects/{id}/unarchive` |
| FR-05 | `/projects/{id}/members`, `/projects/{id}/members/{userId}` |
| FR-06, FR-08 | `/projects/{id}/tasks` (POST), `/tasks/{id}` (GET, PATCH, DELETE) |
| FR-07 | `/tasks/{id}/status` |
| FR-09 | `/projects/{id}/tasks` (GET with query params) |
| FR-10 | `/tasks/{id}/comments`, `/tasks/{id}/comments/{commentId}` |
| FR-11 | `/projects/{id}/dashboard` |
