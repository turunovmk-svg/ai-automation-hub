-- Локальная проверка SQL-семантики, на которую опирается D1-реализация
-- createRunWithIdempotencyKey: PRIMARY KEY на idempotency_keys.key + атомарность batch.
-- ВНИМАНИЕ: это проверка SQLite (движок D1), а не Cloudflare D1 runtime.

PRAGMA foreign_keys = ON;

INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
VALUES ('wf_test', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z');

-- Победитель: run создаётся, затем резервируется ключ.
BEGIN;
INSERT INTO workflow_runs (id, workflow_id, workflow_version, status, created_at)
VALUES ('run_winner', 'wf_test', 1, 'queued', '2026-01-01T00:00:00.000Z');
INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at)
VALUES ('key-1', 'run_winner', 'wf_test', 'hash-1', '2026-01-01T00:00:00.000Z');
COMMIT;

-- Проигравший: вставка run проходит, вставка ключа падает по PRIMARY KEY.
-- .bail on останавливает выполнение -> транзакция не коммитится -> run не сохраняется.
BEGIN;
INSERT INTO workflow_runs (id, workflow_id, workflow_version, status, created_at)
VALUES ('run_loser', 'wf_test', 1, 'queued', '2026-01-01T00:00:00.000Z');
INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at)
VALUES ('key-1', 'run_loser', 'wf_test', 'hash-2', '2026-01-01T00:00:00.000Z');
COMMIT;
