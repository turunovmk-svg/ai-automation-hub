-- 006_workflow_ownership.sql
-- Ownership is intentionally nullable for pre-migration records.
-- NULL means "legacy/unclaimed": the public API must never infer an owner
-- from a workflow/run ID or claim these records for the first authenticated user.
-- Existing data remains inaccessible until an explicit, audited ownership
-- recovery policy is designed; this migration does not silently assign ownership.

ALTER TABLE workflows ADD COLUMN owner_id TEXT;
ALTER TABLE workflow_runs ADD COLUMN owner_id TEXT;
ALTER TABLE idempotency_keys ADD COLUMN owner_id TEXT;

CREATE INDEX IF NOT EXISTS idx_workflows_owner_created
  ON workflows(owner_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_runs_owner_workflow_created
  ON workflow_runs(owner_id, workflow_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_idempotency_owner_key
  ON idempotency_keys(owner_id, key);
