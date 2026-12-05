CREATE TABLE users (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    auth0_sub    TEXT        NOT NULL UNIQUE,
    email        TEXT        NOT NULL,
    name         TEXT,
    zip          TEXT,
    radius_miles INTEGER     NOT NULL DEFAULT 25 CHECK (radius_miles > 0),
    unsubscribed BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
