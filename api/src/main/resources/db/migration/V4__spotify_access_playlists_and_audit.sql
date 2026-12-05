CREATE TABLE access_requests (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status       TEXT        NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'DENIED', 'REVOKED')),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by   BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    decided_at   TIMESTAMPTZ
);

-- A user has at most one open (pending or approved) request; denied/revoked ones stay as history.
CREATE UNIQUE INDEX access_requests_one_open_per_user ON access_requests (user_id)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE TABLE spotify_connections (
    user_id                  BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    spotify_user_id          TEXT        NOT NULL,
    display_name             TEXT,
    refresh_token_ciphertext BYTEA       NOT NULL,
    scopes                   TEXT        NOT NULL,
    needs_reconnect          BOOLEAN     NOT NULL DEFAULT FALSE,
    playlist_id              TEXT,
    playlist_url             TEXT,
    playlist_track_count     INTEGER,
    playlist_built_at        TIMESTAMPTZ,
    last_error               TEXT,
    connected_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- OAuth state for the Spotify connect flow: single use, short lived, tied to the user who started it.
CREATE TABLE spotify_oauth_states (
    state      TEXT PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE releases ADD COLUMN tracks_fetched_at TIMESTAMPTZ;

CREATE TABLE release_tracks (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    release_id         BIGINT  NOT NULL REFERENCES releases (id) ON DELETE CASCADE,
    spotify_uri        TEXT    NOT NULL,
    name               TEXT    NOT NULL,
    artist_spotify_ids TEXT[]  NOT NULL,
    disc_number        INTEGER NOT NULL,
    track_number       INTEGER NOT NULL,
    UNIQUE (release_id, spotify_uri)
);

CREATE INDEX release_tracks_artist_spotify_ids_idx ON release_tracks USING GIN (artist_spotify_ids);

ALTER TABLE job_runs
    ADD COLUMN playlists_built   INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN playlist_failures INTEGER NOT NULL DEFAULT 0;

CREATE TABLE audit_log (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id  BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    action         TEXT        NOT NULL,
    target_user_id BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    before_state   JSONB,
    after_state    JSONB,
    at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX audit_log_at_idx ON audit_log (at DESC);
