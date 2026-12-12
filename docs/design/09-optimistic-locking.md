# Optimistic locking: research and evaluation

Team lead review (Phase 2): "Research and evaluate optimistic locking to handle concurrent updates."
Status: **implemented** on 2026-12-09 as recommended in section 5 (decision D-43). Sections 1–4 are the original evaluation.

## 1. The problem in this API today

Projects and tasks are edited by several people. Today the API uses **last write wins**: whoever saves last overwrites the other person's change without anyone noticing (a "lost update").

There are two kinds of lost update here:

**A. Stale screen (between HTTP requests)**: the most common case.
1. The owner opens task T in the browser: title "Login page", priority MEDIUM.
2. A second owner session (or another tab) changes the priority to HIGH and saves.
3. The first screen still shows MEDIUM. The owner edits only the title and saves, sending `priority: MEDIUM` too if the form sends every field.
4. HIGH is silently lost.

Our `PATCH` only writes the fields that are sent, which already avoids this when the frontend sends only changed fields. It doesn't help when two people change **the same field**: the second one never learns that the first change existed.

**B. Overlapping transactions (inside the server)**: rarer, but it affects *different* fields.
`TaskService.update` and `TaskService.changeStatus` both load the task, change it in memory and let Hibernate flush it. Hibernate writes **every column** of the row on update (we don't use `@DynamicUpdate`). If the owner's title edit and the assignee's status change load the row at the same moment, the transaction that commits second writes back the old value of the field the other one changed:

| Time | Owner: `PATCH /tasks/T` (title) | Assignee: `PATCH /tasks/T/status` |
|---|---|---|
| t1 | reads T (title A, status TODO) | |
| t2 | | reads T (title A, status TODO) |
| t3 | | writes title A, **status IN_PROGRESS**, commits |
| t4 | writes **title B**, status TODO, commits | |
| Result | title B, status **TODO**: the status change is lost | |

PostgreSQL's default isolation (READ COMMITTED) doesn't prevent this, because neither transaction locks the row when it reads it.

Member changes are inserts and deletes protected by the primary key, so they aren't affected. Comments were insert-only at first; since D-48 their authors can edit them, so comments got a `version` too (V7) and editing one requires it, like every other change.

## 2. Options

| Option | How it works | Pros | Cons |
|---|---|---|---|
| **Last write wins** (today) | No checks | Simplest | Lost updates A and B, with no error |
| **`@DynamicUpdate`** | Hibernate writes only changed columns | One annotation | Fixes only case B for *different* fields; same-field conflicts and case A stay |
| **Pessimistic locking** (`SELECT … FOR UPDATE`, `@Lock(PESSIMISTIC_WRITE)`) | The second transaction waits for the first | Fixes case B | Doesn't help case A (the lock ends with the request); holds row locks and pool connections; risk of waits and deadlocks on a small Supabase pool |
| **Optimistic locking** (`@Version`) | Each row has a `version` number. `UPDATE … SET …, version = v+1 WHERE id = ? AND version = v`. If no row matches, someone else changed it first, so the update is refused | No locks held; fixes case B automatically; with the version sent by the client it fixes case A too; standard JPA, supported by Spring Data | The client must handle a 409 conflict (reload and retry); the API contract gets a `version` field |
| **ETag / `If-Match`** headers | The same version, sent as an HTTP `ETag` header and returned in `If-Match`; mismatch gives `412 Precondition Failed` | The HTTP-standard way | Same database work as `@Version`; more work in the frontend and the Postman collection; CORS must expose `ETag` |

## 3. How optimistic locking would work here

1. **Migration `V6__add_version_columns.sql`**: `ALTER TABLE tasks ADD COLUMN version bigint NOT NULL DEFAULT 0;` and the same for `projects`.
2. **Entities**: `@Version private long version;` on `Task` and `Project`. Hibernate then adds `AND version = ?` to every update and increases the number.
3. **Responses**: `TaskResponse` and `ProjectResponse` get a `version` field.
4. **Requests**: `PATCH /tasks/{id}`, `PATCH /tasks/{id}/status` and `PATCH /projects/{id}` require a `version`. If it doesn't match the current one, the service throws a `ConflictException` before changing anything. (It was optional at first so existing clients kept working; the team lead's Phase 3 review made it required, D-44, so no request can skip the check.)
5. **Errors**: `GlobalExceptionHandler` maps Spring's `ObjectOptimisticLockingFailureException` (case B) to the same 409, "This task was changed by someone else. Reload it and try again."
6. **Frontend (Phase 3/4)**: keep `version` from the last response, send it with each edit, and on 409 show the message and reload the task.
7. **Tests**: a service test for a stale version, an integration test with two users editing the same task (second gets 409, database keeps the first change), and a test that runs two transactions in parallel on the same row.

Rough size: one migration, two entity fields, three request DTOs, one handler, about 8 tests and the Postman additions, which is a small branch (about half a day).

## 4. Evaluation

| Criterion | Last write wins | `@DynamicUpdate` | Pessimistic | **Optimistic `@Version`** | ETag |
|---|---|---|---|---|---|
| Stops case A (stale screen) | No | No | No | **Yes** (with `version` in the request) | Yes |
| Stops case B (overlapping requests) | No | Partly | Yes | **Yes** | Yes |
| Holds database locks | No | No | Yes | **No** | No |
| Fits a small Supabase connection pool (5) | Yes | Yes | Risky | **Yes** | Yes |
| Changes the API contract | No | No | No | **Adds one field** | Adds headers |
| Effort | None | Tiny | Small | **Small** | Medium |

For a task board where conflicts are rare but should never be silent, optimistic locking is the usual choice. Pessimistic locking suits short, high-contention updates (counters, stock), which we don't have.

## 5. Recommendation

Use **optimistic locking with a `version` field** on tasks and projects, as described in section 3. The client sends `version` back in the request body; ETag headers aren't needed for V1.

**When:** before the Phase 3 frontend is built, because the frontend is built against the API contract and `version` is part of that contract. Adding it later would mean changing the screens again in Phase 4.

**Done** (D-43), before Phase 3. One addition to section 3: removing a member unassigns their tasks with a bulk JPQL update, which skips `@Version`, so that query increases `version` itself; otherwise a screen loaded before the removal could put the old assignee back.

## References
- Jakarta Persistence 3.2 specification, section 3.4 "Optimistic Locking and Concurrency" (`@Version`).
- Hibernate ORM user guide, "Locking": optimistic (`@Version`) and pessimistic (`LockModeType`) locking.
- Spring Data JPA reference, "Locking"; Spring's `ObjectOptimisticLockingFailureException`.
- PostgreSQL documentation, chapter 13.2 "Transaction Isolation" (READ COMMITTED behavior on concurrent updates).
- RFC 9110, sections 8.8.3 (`ETag`) and 13.1.1 (`If-Match`).
