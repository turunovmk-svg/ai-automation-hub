# Android AI Automation Hub — D1 Migration Plan

## Migration sequence and deployment gate

The checked-in workflow API migration chain is ordered `001`–`009`. Migrations `006_add_outbox_dedupe_key.sql`, `007_add_updated_at.sql`, and `008_add_last_queued_recovery_at.sql` restore the historical sequence recorded in the observed workflow D1 migration ledger; `009_workflow_ownership.sql` adds nullable ownership without claiming legacy rows. Do not renumber or apply the account Worker migrations (`0001`–`0006`) to this workflow database.

The backend SQL CI check applies the full chain to a fresh SQLite database and asserts the required columns/indexes. This validates SQLite/D1-compatible migration syntax, not the deployed Cloudflare database or Worker. Production writes and deployment remain prohibited until the live database target, migration ledger, schema, Worker entrypoint and API contract are explicitly reconciled. The account Worker config has a separate name (`ai-automation-hub-account-api`) to avoid overwriting the workflow Worker script.


## Overview

This document outlines the technical plan for migrating the backend's in-memory storage (WorkflowStorage and RunStorage) to Cloudflare D1. The current in-memory implementation loses all data on Worker restart. D1 provides durable, SQL-based storage within the Cloudflare ecosystem, eliminating data loss on Worker restart and enabling multi-instance consistency.

## 1. D1 Schema Design

### Table: workflows
Stores workflow definitions.

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| id | TEXT | PRIMARY KEY | Workflow UUID |
| name | TEXT | NOT NULL | Human-readable name |
| version | INTEGER | NOT NULL DEFAULT 1 | Schema/definition version |
| definition | TEXT | NOT NULL | JSON-serialized workflow definition (nodes + connections) |
| created_at | TEXT | NOT NULL | ISO 8601 timestamp |
| updated_at | TEXT | NOT NULL | ISO 8601 timestamp |

### Table: workflow_runs
Stores workflow execution instances.

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| id | TEXT | PRIMARY KEY | Run UUID |
| workflow_id | TEXT | NOT NULL, FK → workflows(id) | Parent workflow |
| workflow_version | INTEGER | NOT NULL | Version of workflow at run time |
| status | TEXT | NOT NULL DEFAULT 'queued' | queued/running/completed/failed/cancelled |
| input | TEXT | NULLABLE | JSON-serialized input parameters |
| output | TEXT | NULLABLE | JSON-serialized output results |
| error | TEXT | NULLABLE | JSON-serialized error info |
| created_at | TEXT | NOT NULL | ISO 8601 timestamp |
| started_at | TEXT | NULLABLE | ISO 8601 timestamp |
| finished_at | TEXT | NULLABLE | ISO 8601 timestamp |

### Table: workflow_run_steps
Stores individual step executions within a run.

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| id | TEXT | PRIMARY KEY | Step run UUID |
| run_id | TEXT | NOT NULL, FK → workflow_runs(id) | Parent run |
| node_id | TEXT | NOT NULL | Node ID from workflow definition |
| status | TEXT | NOT NULL DEFAULT 'queued' | queued/running/completed/failed/cancelled/skipped |
| attempt | INTEGER | NOT NULL DEFAULT 1 | Retry attempt number |
| input | TEXT | NULLABLE | JSON-serialized step input (snapshot) |
| output | TEXT | NULLABLE | JSON-serialized step output |
| error | TEXT | NULLABLE | JSON-serialized error info |
| started_at | TEXT | NULLABLE | ISO 8601 timestamp |
| finished_at | TEXT | NULLABLE | ISO 8601 timestamp |

## 2. Indexes and Constraints

### Indexes
- `idx_workflow_runs_workflow_id` ON workflow_runs(workflow_id) — lookup runs by workflow
- `idx_workflow_runs_status` ON workflow_runs(status) — filter by status
- `idx_workflow_run_steps_run_id` ON workflow_run_steps(run_id) — lookup steps by run
- `idx_workflow_run_steps_node_id` ON workflow_run_steps(node_id) — lookup steps by node

### Foreign Keys
- workflow_runs.workflow_id → workflows(id) (ON DELETE CASCADE)
- workflow_run_steps.run_id → workflow_runs.id (ON DELETE CASCADE)

## 3. Workflow Versioning and Snapshots

Each `workflow_runs` row stores `workflow_version` (the version at creation time) and stores a full JSON snapshot of the workflow definition at creation time via `workflow_definition_snapshot`. This ensures that updating a workflow definition does not alter historical run results. The `workflow_definition_snapshot` field in `WorkflowRun` TypeScript type corresponds to the serialized `definition` column in `workflows` (or a separate column if we want to snapshot at run time specifically).

Note: D1 does not support JSONB natively. JSON is stored as TEXT and serialized/deserialized on read/write.

## 4. Atomicity of Run State + Step Updates

D1 supports transactions via `db.batch()`. To atomically update run status and step results:

```typescript
await db.batch([
  db.prepare(`UPDATE workflow_runs SET status = ?, updated_at = ? WHERE id = ?`)
    .bind(status, now, runId),
  db.prepare(`INSERT INTO workflow_run_steps (id, run_id, node_id, status, input, output, error, started_at, finished_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`)
    .bind(stepId, runId, nodeId, status, JSON.stringify(input), JSON.stringify(output), JSON.stringify(error), startedAt, finishedAt),
])
```

Both operations commit together or not at all.

## 5. Storage Interface Design

The existing `WorkflowStorage` and `RunStorage` interfaces should be kept unchanged. Create a new `D1WorkflowStorage` and `D1RunStorage` class implementing the same interfaces, backed by D1 queries instead of in-memory maps. This keeps HTTP handlers (`index.ts`) unchanged.

```typescript
class D1WorkflowStorage implements WorkflowStorage {
  constructor(private db: D1Database) {}
  
  async list(): Promise<WorkflowListItem[]> { ... }
  async getById(id: string): Promise<WorkflowDefinition | undefined> { ... }
  async create(request: CreateWorkflowRequest): Promise<WorkflowDefinition> { ... }
  async update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined> { ... }
}

class D1RunStorage implements RunStorage {
  constructor(private db: D1Database) {}
  
  async create(runData: {...}): Promise<WorkflowRun> { ... }
  async getById(id: string): Promise<WorkflowRun | undefined> { ... }
  async listByWorkflow(workflowId: string): Promise<WorkflowRun[]> { ... }
  async updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined> { ... }
}
```

## 6. Migration SQL

```sql
-- 001_initial_schema.sql
CREATE TABLE IF NOT EXISTS workflows (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  definition TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS workflow_runs (
  id TEXT PRIMARY KEY,
  workflow_id TEXT NOT NULL REFERENCES workflows(id) ON DELETE CASCADE,
  workflow_version INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'queued',
  input TEXT,
  output TEXT,
  error TEXT,
  created_at TEXT NOT NULL,
  started_at TEXT,
  finished_at TEXT
);

CREATE TABLE IF NOT EXISTS workflow_run_steps (
  id TEXT PRIMARY KEY,
  run_id TEXT NOT NULL REFERENCES workflow_runs(id) ON DELETE CASCADE,
  node_id TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'queued',
  attempt INTEGER NOT NULL DEFAULT 1,
  input TEXT,
  output TEXT,
  error TEXT,
  started_at TEXT,
  finished_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_workflow_runs_workflow_id ON workflow_runs(workflow_id);
CREATE INDEX IF NOT EXISTS idx_workflow_runs_status ON workflow_runs(status);
CREATE INDEX IF NOT EXISTS idx_workflow_run_steps_run_id ON workflow_run_steps(run_id);
CREATE INDEX IF NOT EXISTS idx_workflow_run_steps_node_id ON workflow_run_steps(node_id);
```

Apply via `db.exec(sql)` on first deployment.

## 7. Error Handling, Size Limits, Concurrency

| Concern | Handling |
|---------|----------|
| D1 query errors | Wrap in try/catch, return 500 error response |
| Storage size limits | D1 has per-database size limits (currently 5GB for free tier). Enforce via existing `checkSize()` on inputs/outputs before writing. |
| Concurrent requests | D1 serializes writes per database. Concurrent `db.batch()` calls are serialized automatically. Read-heavy workloads scale well. |
| Concurrent run creation | Each run gets a unique UUID via `crypto.randomUUID()`, preventing ID collisions. |

## 8. What D1 Does NOT Solve

| Concern | Reason | Mitigation |
|---------|--------|------------|
| Long-running synchronous execution | Workers have execution time limits (50ms CPU per request on free tier). Long-running workflows will time out. | Move execution to Cloudflare Durable Objects or Queue-based async processing. |
| Background/retry tasks | D1 is storage-only; no built-in task scheduling or retry mechanism. | Use Cloudflare Queue or Cron Triggers for retries and background processing. |
| Concurrent execution of same runId | D1 provides serialization but not application-level idempotency. | Implement idempotency key checking at the application layer before creating runs. |

## 9. What D1 Does NOT Solve

| Data | Current Behavior | After D1 Migration |
|------|-----------------|-------------------|
| Workflow definitions | Lost on restart | Persisted in `workflows` table |
| Workflow runs | Lost on restart | Persisted in `workflow_runs` table |
| Workflow run steps | Lost on restart | Persisted in `workflow_run_steps` table |
| In-memory idempotency store | Lost on restart | Replace with D1 table `idempotency_keys(id TEXT PRIMARY KEY, workflow_id TEXT, status TEXT, created_at TEXT)` |

## 10. Migration Steps

1. Create `docs/d1-migration-plan.md` (this document)
2. Create D1 database via `wrangler d1 create ai-automation-hub-db`
3. Apply `001_initial_schema.sql` via `wrangler d1 execute ai-automation-hub-db --file=./schema.sql`
4. Implement `D1WorkflowStorage` and `D1RunStorage` classes
5. Update `index.ts` to instantiate D1 storages with the `DB` binding
6. Deploy via `wrangler deploy`
7. Verify existing tests still pass (no API changes)

## Files to Create/Modify

| File | Action |
|------|--------|
| `docs/d1-migration-plan.md` | Create (this document) |
| `backend/src/workflow/d1-storage.ts` | Create: D1WorkflowStorage and D1RunStorage classes |
| `backend/src/index.ts` | Modify: Instantiate D1 storages instead of in-memory when DB binding available |
| `migrations/001_initial_schema.sql` | Create: SQL migration file |
| `wrangler.toml` | Modify: Add `[[d1_databases]]` binding if not present |

## 11. Testing Strategy

- Unit tests: Test D1 storage classes with a mock D1Database or integration test against a real D1 database
- Integration tests: Full HTTP API flow (create workflow → create run → execute → get run → get steps)
- Concurrency tests: Concurrent runs on same workflow
- Rollback tests: Failed transaction leaves database in consistent state
