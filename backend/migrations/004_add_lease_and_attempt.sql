-- Добавление полей аренды и попыток в таблицу workflow_runs
-- Подготовка к фоновому исполнению workflow (Этап A из аудита №60)
-- Создание run само по себе не увеличивает attempt;
-- увеличение происходит при успешном атомарном захвате run исполнителем.
ALTER TABLE workflow_runs ADD COLUMN lease_token TEXT NULL;
ALTER TABLE workflow_runs ADD COLUMN lease_until TEXT NULL;
ALTER TABLE workflow_runs ADD COLUMN attempt INTEGER NOT NULL DEFAULT 0;
ALTER TABLE workflow_runs ADD COLUMN max_attempts INTEGER NOT NULL DEFAULT 5;
