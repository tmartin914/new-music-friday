-- Spotify enforces separate, undocumented quotas per endpoint; a long 429 on one endpoint doesn't affect others.
-- Pauses survive restarts so a redeploy or free-tier wake-up doesn't call an endpoint that's still locked.
CREATE TABLE spotify_rate_limits (
    endpoint      TEXT PRIMARY KEY,
    blocked_until TIMESTAMPTZ NOT NULL,
    reason        TEXT
);

-- Calls per endpoint per UTC day, to learn the actual quotas.
CREATE TABLE spotify_call_counts (
    day          DATE    NOT NULL,
    endpoint     TEXT    NOT NULL,
    calls        INTEGER NOT NULL DEFAULT 0,
    rate_limited INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (day, endpoint)
);
