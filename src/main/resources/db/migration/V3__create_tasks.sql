-- Tasks (spec FR-06 to FR-09, FR-11, section 8).
-- Status/priority are varchar + CHECK rather than PostgreSQL enums (decision D-10).
-- The assignee must be a project member: enforced in the service layer (spec section 8, D-11).
-- due_date is date-only; "overdue" compares it with the current UTC date.

CREATE TABLE tasks (
    id          uuid          NOT NULL DEFAULT gen_random_uuid(),
    project_id  uuid          NOT NULL,
    assignee_id uuid,
    title       varchar(200)  NOT NULL,
    description varchar(5000),
    status      varchar(20)   NOT NULL DEFAULT 'TODO',
    priority    varchar(10)   NOT NULL DEFAULT 'MEDIUM',
    due_date    date,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    updated_at  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT fk_tasks_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_tasks_assignee FOREIGN KEY (assignee_id) REFERENCES users (id),
    CONSTRAINT ck_tasks_title_not_blank CHECK (title ~ '\S'),
    CONSTRAINT ck_tasks_status CHECK (status IN ('TODO', 'IN_PROGRESS', 'DONE')),
    CONSTRAINT ck_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH'))
);

-- Filters, sorting/pagination, dashboard counts and the overdue query are all per project.
CREATE INDEX ix_tasks_project_status     ON tasks (project_id, status);
CREATE INDEX ix_tasks_project_priority   ON tasks (project_id, priority);
CREATE INDEX ix_tasks_project_created_at ON tasks (project_id, created_at);
CREATE INDEX ix_tasks_project_due_date   ON tasks (project_id, due_date);
-- "Assigned to me" and unassigning a removed member's tasks.
CREATE INDEX ix_tasks_assignee_id        ON tasks (assignee_id);
