-- 006_add_outbox_dedupe_key.sql
-- Restores the historical migration recorded by the live workflow D1 database.
-- NULL remains allowed for legacy rows; the unique index permits multiple NULLs in SQLite/D1.
ALTER TABLE outbox ADD COLUMN dedupe_key TEXT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_outbox_dedupe_key ON outbox(dedupe_key);
