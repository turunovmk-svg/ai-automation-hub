-- Таблица outbox для подготовки к фоновому исполнению (Этап B из аудита №60)
-- Каждая запись однозначно связана с одним run через внешний ключ
-- published = 0 означает "не опубликовано", 1 — "опубликовано"
CREATE TABLE IF NOT EXISTS outbox (
  id TEXT PRIMARY KEY,
  run_id TEXT NOT NULL REFERENCES workflow_runs(id) ON DELETE CASCADE,
  payload TEXT NOT NULL,
  published INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL,
  published_at TEXT NULL,
  publish_attempts INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_outbox_run_id ON outbox(run_id);
CREATE INDEX IF NOT EXISTS idx_outbox_published_created ON outbox(published, created_at);
