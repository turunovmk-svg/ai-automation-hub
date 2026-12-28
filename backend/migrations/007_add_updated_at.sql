-- 007_add_updated_at.sql
-- Restores the historical migration recorded by the live workflow D1 database.
-- Empty default preserves compatibility for rows created before this column existed.
ALTER TABLE workflow_runs ADD COLUMN updated_at TEXT NOT NULL DEFAULT '';
