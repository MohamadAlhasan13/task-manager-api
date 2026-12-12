# 3. Database Design (ERD)

PostgreSQL (Supabase in shared environments, Docker locally). The schema is created only by Flyway migrations; Hibernate runs with `ddl-auto: validate`.

## Entity-relationship diagram

```mermaid
erDiagram
    users ||--o{ projects : "owns"
    users ||--o{ project_members : "is member via"
    projects ||--|{ project_members : "has"
    projects ||--o{ tasks : "contains"
    users |o--o{ tasks : "is assigned"
    tasks ||--o{ comments : "has"
    users ||--o{ comments : "writes"

    users {
        uuid id PK
        varchar name "NOT NULL, 1-100"
        varchar email UK "NOT NULL, stored lowercase"
        varchar password_hash "NOT NULL, BCrypt"
        timestamptz created_at "NOT NULL, default now()"
    }

    projects {
        uuid id PK
        uuid owner_id FK "NOT NULL -> users"
        varchar name "NOT NULL, 1-100"
        varchar description "NULL, max 2000"
        boolean archived "NOT NULL, default false"
        timestamptz created_at "NOT NULL"
        timestamptz updated_at "NOT NULL"
        bigint version "NOT NULL, default 0"
    }

    project_members {
        uuid project_id PK, FK "-> projects"
        uuid user_id PK, FK "-> users"
        timestamptz joined_at "NOT NULL"
    }

    tasks {
        uuid id PK
        uuid project_id FK "NOT NULL -> projects"
        uuid assignee_id FK "NULL -> users"
        varchar title "NOT NULL, 1-200, not blank"
        varchar description "NULL, max 5000"
        varchar status "NOT NULL, TODO|IN_PROGRESS|DONE"
        varchar priority "NOT NULL, LOW|MEDIUM|HIGH"
        date due_date "NULL, date only"
        timestamptz created_at "NOT NULL"
        timestamptz updated_at "NOT NULL"
        bigint version "NOT NULL, default 0"
    }

    comments {
        uuid id PK
        uuid task_id FK "NOT NULL -> tasks"
        uuid author_id FK "NOT NULL -> users"
        varchar body "NOT NULL, 1-2000"
        timestamptz created_at "NOT NULL"
        timestamptz edited_at "NULL until edited"
        bigint version "NOT NULL, default 0"
    }
```

**Reading the diagram:** a user owns many projects; a project has one or more members (at least the owner); a project contains many tasks; a task has zero or one assignee; a task has many comments, each written by one user.

## Tables

### users
| Column | Type | Constraints |
|---|---|---|
| id | `uuid` | PK, default `gen_random_uuid()` |
| name | `varchar(100)` | NOT NULL, not blank |
| email | `varchar(254)` | NOT NULL, UNIQUE, `CHECK (email = lower(email) AND email !~ '^\s\|\s$')`, not blank |
| password_hash | `varchar(100)` | NOT NULL |
| created_at | `timestamptz` | NOT NULL, default `now()` |

The service lowercases and trims emails before saving and searching (`User.normalizeEmail`). The CHECK makes the database reject anything that slipped through, so the UNIQUE constraint really means "unique ignoring case".

**"Not blank"** in these tables is `CHECK (column ~ '\S')`: the value must contain at least one non-whitespace character. A `length(btrim(column)) > 0` check would not be enough, because `btrim()` only removes spaces, so a value of only tabs or newlines would pass (a test caught this).

Every constraint has an explicit name (`pk_`, `uq_`, `fk_`, `ck_` prefixes), so database errors say exactly which rule was broken.

### projects
| Column | Type | Constraints |
|---|---|---|
| id | `uuid` | PK |
| owner_id | `uuid` | NOT NULL, FK → `users(id)` |
| name | `varchar(100)` | NOT NULL, not blank |
| description | `varchar(2000)` | NULL |
| archived | `boolean` | NOT NULL, default `false` |
| created_at, updated_at | `timestamptz` | NOT NULL, default `now()` |
| version | `bigint` | NOT NULL, default 0, not negative; optimistic locking (V6) |

### project_members
| Column | Type | Constraints |
|---|---|---|
| project_id | `uuid` | PK (part 1), FK → `projects(id)` ON DELETE CASCADE |
| user_id | `uuid` | PK (part 2), FK → `users(id)` |
| joined_at | `timestamptz` | NOT NULL, default `now()` |

The owner always has a row here too (spec section 8), so "is this user in the project?" is one lookup for everyone. Ownership itself comes from `projects.owner_id`, so there's no role column that could disagree with it.

### tasks
| Column | Type | Constraints |
|---|---|---|
| id | `uuid` | PK |
| project_id | `uuid` | NOT NULL, FK → `projects(id)` ON DELETE CASCADE |
| assignee_id | `uuid` | NULL, FK → `users(id)` |
| title | `varchar(200)` | NOT NULL, not blank |
| description | `varchar(5000)` | NULL |
| status | `varchar(20)` | NOT NULL, default `'TODO'`, `CHECK (status IN ('TODO','IN_PROGRESS','DONE'))` |
| priority | `varchar(10)` | NOT NULL, default `'MEDIUM'`, `CHECK (priority IN ('LOW','MEDIUM','HIGH'))` |
| due_date | `date` | NULL |
| created_at, updated_at | `timestamptz` | NOT NULL, default `now()` |
| version | `bigint` | NOT NULL, default 0, not negative; optimistic locking (V6) |

### comments
| Column | Type | Constraints |
|---|---|---|
| id | `uuid` | PK |
| task_id | `uuid` | NOT NULL, FK → `tasks(id)` ON DELETE CASCADE |
| author_id | `uuid` | NOT NULL, FK → `users(id)` |
| body | `varchar(2000)` | NOT NULL, not blank |
| created_at | `timestamptz` | NOT NULL, default `now()` |
| edited_at | `timestamptz` | NULL until the author edits the comment (V7) |
| version | `bigint` | NOT NULL, default 0, not negative; optimistic locking (V7) |

## Indexes
PostgreSQL doesn't index foreign keys automatically, so they're added explicitly.

| Index | Serves |
|---|---|
| `users(email)` (UNIQUE) | Login, add member by email |
| `projects(owner_id)` | Projects I own |
| `project_members(user_id)` | "My projects" list. `(project_id, user_id)` is already covered by the PK |
| `tasks(project_id, status)` | Status filter, dashboard counts |
| `tasks(project_id, priority)` | Priority filter |
| `tasks(project_id, created_at)` | Default sort and pagination |
| `tasks(project_id, due_date)` | Due-date sort, overdue query |
| `tasks(assignee_id)` | "Assigned to me", unassign on member removal |
| `comments(task_id, created_at)` | Comments of a task, oldest first |
| `comments(author_id)` | Foreign key lookups |
| `tasks USING gin (title gin_trgm_ops)` *(optional)* | Fast `ILIKE '%text%'` title search via the `pg_trgm` extension (available on Supabase). Can be added later if search gets slow |

## Design decisions
| Decision | Why |
|---|---|
| UUID primary keys | Required by the spec; also don't reveal how many rows exist and are safe to show in URLs |
| `timestamptz` for timestamps | Stored as UTC instant (spec: timestamps in UTC). JDBC session time zone is UTC |
| `date` for `due_date` | Spec: date-only due dates; "overdue" compares with the current UTC date |
| `varchar` + CHECK for status/priority instead of PostgreSQL `ENUM` | Easier to change in a migration; maps cleanly to Java enums with `@Enumerated(STRING)` |
| Assignee membership checked in the **service layer** | Spec section 8 says so explicitly. Removing a member clears their assignments in the same transaction, so data stays consistent |
| `ON DELETE CASCADE` from tasks to comments | Task deletion removes comments inside the same transaction (business rule). The service also runs the delete in `@Transactional` |
| No `ON DELETE` cascade from users | Deleting users isn't a V1 feature; the default (restrict) prevents accidental data loss |
| Archive flag instead of deleting projects | Spec: archived projects remain readable |
| `updated_at` set by JPA (`@PreUpdate`) | Keeps logic in one place (the app) rather than DB triggers |

| Row-level security on, with no policies | Spec section 11: Supabase's public Data API roles (`anon`, `authenticated`) can read and write nothing. The backend connects as the table owner, which RLS doesn't apply to. Authorization is still done in the backend |

## Migrations (Phase 2)
In `src/main/resources/db/migration`. They run in every environment (local Docker, test containers, Supabase).

| File | Contents |
|---|---|
| `V1__create_users.sql` | `users` table, unique email, normalized-email and not-blank checks |
| `V2__create_projects_and_members.sql` | `projects`, `project_members`, indexes |
| `V3__create_tasks.sql` | `tasks`, status/priority checks and defaults, indexes |
| `V4__create_comments.sql` | `comments`, indexes |
| `V5__enable_row_level_security.sql` | Enables RLS with no policies on all 5 tables. Plain PostgreSQL supports the same statements, so it runs locally too |
| `V6__add_version_columns.sql` | `projects.version` and `tasks.version` for optimistic locking (D-43) |
| `V7__comment_edits.sql` | `comments.version` and `comments.edited_at` for editing your own comments (D-48) |

The optional `pg_trgm` title-search index isn't created yet; it would go in a new migration if search gets slow.

JPA entities in the `entity` package map these tables one to one (`User`, `Project`, `ProjectMember` with `ProjectMemberId`, `Task`, `Comment`, plus the `TaskStatus` and `TaskPriority` enums). Hibernate runs with `ddl-auto: validate`, so the app doesn't start if an entity and its table disagree.

Applied migrations are never edited; changes go in a new `V<n>__...sql` file.
