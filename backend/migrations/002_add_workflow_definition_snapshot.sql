-- 002_add_workflow_definition_snapshot.sql
-- Добавление колонки workflow_definition_snapshot в таблицу workflow_runs
-- Applied via: wrangler d1 execute ai-automation-hub-db --file=./migrations/002_add_workflow_definition_snapshot.sql

ALTER TABLE workflow_runs ADD COLUMN workflow_definition_snapshot TEXT;
