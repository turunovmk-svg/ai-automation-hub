-- 003_idempotency_keys.sql
-- Идемпотентные ключи для POST /workflows/:id/runs.
-- PRIMARY KEY по (key) даёт атомарную гарантию уникальности в D1:
-- конкурентный INSERT с тем же ключом падает с constraint error,
-- и проигравший запрос читает существующую запись вместо создания run.
CREATE TABLE IF NOT EXISTS idempotency_keys (
  key TEXT PRIMARY KEY,
  run_id TEXT NOT NULL REFERENCES workflow_runs(id) ON DELETE CASCADE,
  workflow_id TEXT NOT NULL,
  request_hash TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_idempotency_keys_run_id ON idempotency_keys(run_id);
