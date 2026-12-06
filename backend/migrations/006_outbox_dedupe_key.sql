-- Дедупликация recovery-сообщений в outbox (Этап recovery, задача №70).
-- dedupe_key позволяет идемпотентно создавать сообщение восстановления:
-- повторный INSERT с тем же ключом отклоняется UNIQUE-индексом,
-- поэтому планировщик не плодит бесконечные дубли.
-- Существующие записи (созданные до 006) имеют dedupe_key = NULL;
-- SQLite допускает множество NULL в UNIQUE-индексе, конфликта нет.
ALTER TABLE outbox ADD COLUMN dedupe_key TEXT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_outbox_dedupe_key ON outbox(dedupe_key);
