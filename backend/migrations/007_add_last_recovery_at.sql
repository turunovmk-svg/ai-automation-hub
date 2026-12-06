-- Миграция 007: отметка времени последнего recovery-скана для run.
-- Используется recovery-сканером (d1-storage: last_recovery_at = NULL при re-claim),
-- чтобы не пересоздавать recovery-сообщения для уже обработанных истёкших аренд.
ALTER TABLE workflow_runs ADD COLUMN last_recovery_at TEXT NULL;
