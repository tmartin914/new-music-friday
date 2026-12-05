CREATE TABLE artists (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    spotify_id TEXT        NOT NULL UNIQUE,
    name       TEXT        NOT NULL,
    image_url  TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE subscriptions (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    artist_id  BIGINT      NOT NULL REFERENCES artists (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, artist_id)
);

CREATE INDEX subscriptions_artist_id_idx ON subscriptions (artist_id);
