-- When the artist's shows were last fetched from Ticketmaster (or confirmed unmatched), for "checked 2 hours ago".
ALTER TABLE artists ADD COLUMN concerts_refreshed_at TIMESTAMPTZ;

UPDATE artists a SET concerts_refreshed_at = (SELECT max(c.fetched_at) FROM concerts c WHERE c.artist_id = a.id);
