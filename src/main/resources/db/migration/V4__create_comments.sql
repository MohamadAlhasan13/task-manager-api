-- Task comments (spec FR-10, section 8).
-- Deleting a task removes its comments (business rule); the service also runs it in a transaction.

CREATE TABLE comments (
    id         uuid          NOT NULL DEFAULT gen_random_uuid(),
    task_id    uuid          NOT NULL,
    author_id  uuid          NOT NULL,
    body       varchar(2000) NOT NULL,
    created_at timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT pk_comments PRIMARY KEY (id),
    CONSTRAINT fk_comments_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT fk_comments_author FOREIGN KEY (author_id) REFERENCES users (id),
    CONSTRAINT ck_comments_body_not_blank CHECK (body ~ '\S')
);

-- Comments of a task, oldest first.
CREATE INDEX ix_comments_task_created_at ON comments (task_id, created_at);
CREATE INDEX ix_comments_author_id       ON comments (author_id);
