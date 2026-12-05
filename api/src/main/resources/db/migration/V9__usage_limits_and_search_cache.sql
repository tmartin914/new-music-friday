-- Admin overrides of per-user limits. No row: the default. max_uses NULL: unlimited.
CREATE TABLE limit_overrides (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    limit_key  TEXT        NOT NULL,
    max_uses   INTEGER CHECK (max_uses >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, limit_key)
);

-- One row per limited action (search, follow, playlist update); pruned once older than any limit's window.
CREATE TABLE usage_events (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id   BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    limit_key TEXT        NOT NULL,
    at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX usage_events_user_limit_at_idx ON usage_events (user_id, limit_key, at);

INSERT INTO limit_overrides (user_id, limit_key, max_uses)
SELECT id, 'playlist-update', playlist_update_limit FROM users WHERE playlist_update_limit IS NOT NULL;

INSERT INTO usage_events (user_id, limit_key, at)
SELECT target_user_id, 'playlist-update', at FROM audit_log
WHERE action = 'PLAYLIST_UPDATE_REQUESTED' AND target_user_id IS NOT NULL AND at > now() - INTERVAL '1 day';

ALTER TABLE users DROP COLUMN playlist_update_limit;

-- Spotify artist search results by normalized query, so repeated searches don't spend the app's Spotify quota.
CREATE TABLE artist_search_cache (
    query      TEXT PRIMARY KEY,
    results    JSONB       NOT NULL,
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
