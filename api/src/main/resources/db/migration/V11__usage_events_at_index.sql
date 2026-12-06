-- The weekly prune deletes by age alone, which the (user_id, limit_key, at) index can't serve.
CREATE INDEX usage_events_at_idx ON usage_events (at);
