-- Editing and deleting your own comments (decision D-48).
-- "version" gives comments the same optimistic locking as projects and tasks (D-43, D-44).
-- "edited_at" stays NULL until the author first edits the comment, so the screen can show "edited".

ALTER TABLE comments ADD COLUMN version   bigint      NOT NULL DEFAULT 0;
ALTER TABLE comments ADD COLUMN edited_at timestamptz NULL;

ALTER TABLE comments ADD CONSTRAINT ck_comments_version_not_negative CHECK (version >= 0);
