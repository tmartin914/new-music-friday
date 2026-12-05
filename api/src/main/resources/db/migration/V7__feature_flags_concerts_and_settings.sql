CREATE TABLE feature_flags (
    key         TEXT PRIMARY KEY,
    description TEXT        NOT NULL,
    enabled     BOOLEAN     NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- A user's override wins over the flag's global setting.
CREATE TABLE flag_overrides (
    flag_key   TEXT        NOT NULL REFERENCES feature_flags (key) ON DELETE CASCADE,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    enabled    BOOLEAN     NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (flag_key, user_id)
);

INSERT INTO feature_flags (key, description, enabled) VALUES
    ('concerts', 'Upcoming shows near the user''s zip code, on the site and in the weekly email', FALSE),
    ('playlist-build', 'Spotify playlist builds, weekly and on demand', TRUE);

ALTER TABLE users ADD CONSTRAINT users_zip_format CHECK (zip IS NULL OR zip ~ '^[0-9]{5}$');

-- The artist's Ticketmaster attraction; null id with a checked_at means no match was found then.
ALTER TABLE artists
    ADD COLUMN ticketmaster_attraction_id TEXT,
    ADD COLUMN ticketmaster_checked_at    TIMESTAMPTZ;

-- Upcoming US shows per followed artist, replaced on each refresh. Users are matched by distance from their zip.
CREATE TABLE concerts (
    artist_id  BIGINT           NOT NULL REFERENCES artists (id) ON DELETE CASCADE,
    event_id   TEXT             NOT NULL,
    name       TEXT             NOT NULL,
    url        TEXT,
    local_date DATE             NOT NULL,
    local_time TIME,
    venue_id   TEXT,
    venue_name TEXT             NOT NULL,
    city       TEXT,
    latitude   DOUBLE PRECISION NOT NULL,
    longitude  DOUBLE PRECISION NOT NULL,
    onsale_at  TIMESTAMPTZ,
    fetched_at TIMESTAMPTZ      NOT NULL DEFAULT now(),
    PRIMARY KEY (artist_id, event_id)
);

CREATE INDEX concerts_local_date_idx ON concerts (local_date);

-- Shows already included in a user's weekly email, so each is announced once.
CREATE TABLE concert_notifications (
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_id    TEXT        NOT NULL,
    local_date  DATE        NOT NULL,
    notified_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, event_id)
);
