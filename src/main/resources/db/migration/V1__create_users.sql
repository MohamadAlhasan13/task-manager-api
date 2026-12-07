-- Registered users (spec FR-01, section 8).
-- Emails are normalized (trimmed, lowercased) by the application; the CHECKs make the
-- database reject anything that slipped through, so UNIQUE really means "unique ignoring case".
-- "Not blank" checks use the regex \S (at least one non-whitespace character), because
-- btrim() only removes spaces and would accept a value made of tabs or newlines.

CREATE TABLE users (
    id            uuid         NOT NULL DEFAULT gen_random_uuid(),
    name          varchar(100) NOT NULL,
    email         varchar(254) NOT NULL,
    password_hash varchar(100) NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_name_not_blank CHECK (name ~ '\S'),
    CONSTRAINT ck_users_email_normalized CHECK (email = lower(email) AND email !~ '^\s|\s$'),
    CONSTRAINT ck_users_email_not_blank CHECK (email ~ '\S')
);
