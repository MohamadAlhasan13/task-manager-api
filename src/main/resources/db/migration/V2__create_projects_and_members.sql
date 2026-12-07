-- Projects and their members (spec FR-04, FR-05, section 8).
-- The owner also has a project_members row, so "is this user in the project?" is one lookup.
-- Ownership comes only from projects.owner_id (no role column that could disagree with it).
-- Users are never cascade-deleted: deleting users is not a V1 feature.

CREATE TABLE projects (
    id          uuid          NOT NULL DEFAULT gen_random_uuid(),
    owner_id    uuid          NOT NULL,
    name        varchar(100)  NOT NULL,
    description varchar(2000),
    archived    boolean       NOT NULL DEFAULT false,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    updated_at  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT fk_projects_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT ck_projects_name_not_blank CHECK (name ~ '\S')
);

CREATE INDEX ix_projects_owner_id ON projects (owner_id);

CREATE TABLE project_members (
    project_id uuid        NOT NULL,
    user_id    uuid        NOT NULL,
    joined_at  timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT pk_project_members PRIMARY KEY (project_id, user_id),
    CONSTRAINT fk_project_members_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_project_members_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- "My projects": the primary key already covers lookups by (project_id, user_id).
CREATE INDEX ix_project_members_user_id ON project_members (user_id);
