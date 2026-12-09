-- Optimistic locking (decision D-43, docs/design/09-optimistic-locking.md).
-- Every update increases "version" by 1 and only succeeds if the row still has the version it was
-- read with, so two people can't silently overwrite each other's changes.
-- Existing rows start at 0.

ALTER TABLE projects ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE tasks    ADD COLUMN version bigint NOT NULL DEFAULT 0;

ALTER TABLE projects ADD CONSTRAINT ck_projects_version_not_negative CHECK (version >= 0);
ALTER TABLE tasks    ADD CONSTRAINT ck_tasks_version_not_negative CHECK (version >= 0);
