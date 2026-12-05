ALTER TABLE users ADD COLUMN unsubscribe_token UUID NOT NULL UNIQUE DEFAULT gen_random_uuid();

CREATE TABLE releases (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    spotify_album_id  TEXT        NOT NULL UNIQUE,
    name              TEXT        NOT NULL,
    type              TEXT        NOT NULL CHECK (type IN ('ALBUM', 'EP', 'SINGLE', 'COMPILATION')),
    total_tracks      INTEGER     NOT NULL,
    release_date      DATE        NOT NULL,
    image_url         TEXT,
    credited_artists  TEXT[]      NOT NULL,
    first_seen_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX releases_release_date_idx ON releases (release_date);

-- Links a release to the followed artists credited on it; position is the artist's place in the credits.
CREATE TABLE release_artists (
    release_id BIGINT  NOT NULL REFERENCES releases (id) ON DELETE CASCADE,
    artist_id  BIGINT  NOT NULL REFERENCES artists (id),
    position   INTEGER NOT NULL,
    PRIMARY KEY (release_id, artist_id)
);

CREATE INDEX release_artists_artist_id_idx ON release_artists (artist_id);

-- One row per weekly run date; the unique run_date is what makes the job idempotent.
CREATE TABLE job_runs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run_date        DATE        NOT NULL UNIQUE,
    status          TEXT        NOT NULL CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED')),
    attempts        INTEGER     NOT NULL DEFAULT 1,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    artists_checked INTEGER     NOT NULL DEFAULT 0,
    artist_failures INTEGER     NOT NULL DEFAULT 0,
    emails_sent     INTEGER     NOT NULL DEFAULT 0,
    emails_failed   INTEGER     NOT NULL DEFAULT 0,
    error           TEXT
);

CREATE TABLE email_deliveries (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_run_id    BIGINT      NOT NULL REFERENCES job_runs (id),
    user_id       BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status        TEXT        NOT NULL CHECK (status IN ('SENT', 'FAILED')),
    release_count INTEGER     NOT NULL,
    attempted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    error         TEXT,
    UNIQUE (job_run_id, user_id)
);
