-- When an artist's releases were last fetched from Spotify, so back-to-back refreshes can skip them.
ALTER TABLE artists ADD COLUMN releases_checked_at TIMESTAMPTZ;

-- Set while a playlist rebuild is running, so two rebuilds of one user's playlist never overlap.
-- A lease older than a few minutes is treated as abandoned (e.g. the server restarted mid-build).
ALTER TABLE spotify_connections ADD COLUMN build_started_at TIMESTAMPTZ;
