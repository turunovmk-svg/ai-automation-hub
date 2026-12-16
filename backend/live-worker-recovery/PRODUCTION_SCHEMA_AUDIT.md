# Read-only production D1 schema check — 2026-12-16

Target: existing `ai-automation-hub-db` (`b48a0a36-9a8e-4b91-bba3-d2c09f706a21`).

## Verified without writes

- Confirmed presence of `workflows`, `workflow_runs`, `workflow_run_steps`, `outbox`, `idempotency_keys`, `sync_records`, `sessions`, and `users`.
- Confirmed the worker's recovery-related columns exist on `workflow_runs`: `workflow_definition_snapshot`, `lease_token`, `lease_until`, `attempt`, `max_attempts`, `updated_at`, `last_queued_recovery_at`.
- Confirmed `outbox.dedupe_key` and the unique index `idx_outbox_dedupe_key` exist, which is required by the source's `ON CONFLICT(dedupe_key) DO NOTHING` writes.
- The deployed schema's `users` table uses `email`, while the isolated account API's schema uses `username`/password salt/hash. These are separate contracts and must not share a database.

## Safety and limits

- Only `sqlite_master` schema metadata was queried. No user records were read or changed.
- No SQL write, migration, deployment, or queue message was issued.
- This is a point-in-time schema check, not an integration test. It does not prove all runtime queries succeed.
