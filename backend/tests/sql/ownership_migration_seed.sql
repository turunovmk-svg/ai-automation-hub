-- Seed rows under the pre-009 schema to verify ownership migration preserves legacy data.
PRAGMA foreign_keys = ON;
INSERT INTO workflows (id, name, version, definition, created_at, updated_at)
VALUES ('wf_legacy', 'Legacy workflow', 1, '{"nodes":[],"connections":[]}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z');
INSERT INTO workflow_runs (id, workflow_id, workflow_version, status, created_at)
VALUES ('run_legacy', 'wf_legacy', 1, 'completed', '2026-01-01T00:00:00.000Z');
INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at)
VALUES ('legacy-key', 'run_legacy', 'wf_legacy', 'legacy-hash', '2026-01-01T00:00:00.000Z');
INSERT INTO outbox (id, run_id, payload, published, created_at, publish_attempts)
VALUES ('outbox_legacy', 'run_legacy', '{"runId":"run_legacy"}', 1, '2026-01-01T00:00:00.000Z', 0);
