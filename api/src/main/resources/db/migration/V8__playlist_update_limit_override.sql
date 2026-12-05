-- Admin override of the manual playlist updates allowed per 24 hours; NULL means the default.
ALTER TABLE users
    ADD COLUMN playlist_update_limit INTEGER CHECK (playlist_update_limit BETWEEN 0 AND 50);
