-- 008_add_last_queued_recovery_at.sql
-- Restores the historical migration recorded by the live workflow D1 database.
ALTER TABLE workflow_runs ADD COLUMN last_queued_recovery_at TEXT NULL;
