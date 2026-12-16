import type { D1Database } from '@cloudflare/workers-types'
import type {
  WorkflowRun,
  OutboxRecord,
  WorkflowStatus,
  ErrorInfo,
  IdempotencyRecord,
} from './types'

type D1PreparedStatement = {
  bind(...values: unknown[]): D1PreparedStatement
  run(): Promise<{ meta: { changes: number } }>
  first<T>(column?: string): Promise<T | null>
  all(): Promise<{ results: any[] }>
  raw(): Promise<unknown>
}

// Централизованный маппинг строки D1 (snake_case) в WorkflowRun (camelCase)
function mapRunRow(r: Record<string, unknown>): WorkflowRun {
  const parseJson = (v: unknown) => {
    if (v === null || v === undefined) return undefined
    if (typeof v === 'string') { try { return JSON.parse(v) } catch { return undefined } }
    return v
  }
  return {
    id: r.id as string,
    workflowId: r.workflow_id as string,
    workflowVersion: r.workflow_version as number,
    workflowDefinitionSnapshot: parseJson(r.workflow_definition_snapshot),
    status: r.status as WorkflowStatus,
    input: parseJson(r.input),
    output: parseJson(r.output),
    error: parseJson(r.error),
    createdAt: r.created_at as string,
    updatedAt: (r.updated_at as string | null) ?? undefined,
    startedAt: (r.started_at as string | null) ?? undefined,
    finishedAt: (r.finished_at as string | null) ?? undefined,
    leaseToken: (r.lease_token as string | null) ?? undefined,
    leaseUntil: (r.lease_until as string | null) ?? undefined,
    lastQueuedRecoveryAt: (r.last_queued_recovery_at as string | null) ?? undefined,
    attempt: r.attempt as number,
    maxAttempts: r.max_attempts as number,
    steps: [],
  }
}

// Централизованный маппинг строки D1 (snake_case) в OutboxRecord (camelCase)
function mapOutboxRow(r: Record<string, unknown>): OutboxRecord {
  return {
    id: r.id as string,
    runId: r.run_id as string,
    payload: r.payload as string,
    published: r.published === 1,
    createdAt: r.created_at as string,
    publishedAt: (r.published_at as string | null) ?? undefined,
    publishAttempts: r.publish_attempts as number,
    dedupeKey: (r.dedupe_key as string | null) ?? null,
  }
}

// Каноническая сериализация для сравнения определений workflow (ключи сортируются)
function canonicalJson(value: unknown): string {
  if (value === null || typeof value !== 'object') return JSON.stringify(value) ?? 'null'
  if (Array.isArray(value)) return '[' + value.map(canonicalJson).join(',') + ']'
  const obj = value as Record<string, unknown>
  return '{' + Object.keys(obj).sort().map((k) => JSON.stringify(k) + ':' + canonicalJson(obj[k])).join(',') + '}'
}

// Ошибка конфликта определения workflow при существующем ID
export class WorkflowDefinitionConflictError extends Error {
  constructor(public readonly workflowId: string, public readonly reason: string) {
    super(`Workflow "${workflowId}" already exists with a different definition: ${reason}`)
    this.name = 'WorkflowDefinitionConflictError'
  }
}

class D1RunStorage {
  constructor(private db: D1Database) {}

  // Гарантирует наличие родительской записи workflows перед созданием run (FK).
  // При существующем ID с несовместимым определением/версией бросает WorkflowDefinitionConflictError.
  // Возвращает statement для batch (INSERT OR IGNORE — после проверки выше безопасен).
  private async buildWorkflowInsertStatement(workflowId: string, workflowVersion: number, definitionSnapshot: unknown, now: string) {
    const existing = await this.db
      .prepare(`SELECT version, definition FROM workflows WHERE id = ?`)
      .bind(workflowId)
      .first() as unknown as { version: number; definition: string } | null

    if (existing) {
      let existingDef: unknown = null
      try { existingDef = JSON.parse(existing.definition) } catch { existingDef = existing.definition }
      const newCanonical = canonicalJson(definitionSnapshot ?? null)
      const oldCanonical = canonicalJson(existingDef)
      if (oldCanonical !== newCanonical) {
        throw new WorkflowDefinitionConflictError(workflowId, 'definition differs')
      }
      if (existing.version !== workflowVersion) {
        throw new WorkflowDefinitionConflictError(workflowId, `version differs: existing=${existing.version}, requested=${workflowVersion}`)
      }
    }

    const def = definitionSnapshot ?? {}
    const name = (def as { name?: string }).name || workflowId
    return this.db.prepare(
      `INSERT INTO workflows (id, name, version, definition, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)
       ON CONFLICT(id) DO NOTHING`
    ).bind(workflowId, name, workflowVersion, JSON.stringify(def), now, now)
  }

  async create(data: any) {
    const id = 'run_' + crypto.randomUUID()
    const now = new Date().toISOString()
    const run: WorkflowRun = {
      id,
      workflowId: data.workflowId,
      workflowVersion: data.workflowVersion,
      workflowDefinitionSnapshot: data.workflowDefinitionSnapshot,
      input: data.input,
      status: 'queued',
      createdAt: now,
      updatedAt: now,
      attempt: 0,
      maxAttempts: 5,
      steps: [],
    }
    await this.db.batch([
      this.db.prepare(`INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, updated_at, attempt, max_attempts) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`)
        .bind(run.id, run.workflowId, run.workflowVersion, run.workflowDefinitionSnapshot ? JSON.stringify(run.workflowDefinitionSnapshot) : null, run.input ? JSON.stringify(run.input) : null, run.status, run.createdAt, run.updatedAt, run.attempt, run.maxAttempts),
    ])
    return run
  }

  async getById(id: string) {
    const result = await this.db.prepare(`SELECT * FROM workflow_runs WHERE id = ?`).bind(id).first() as unknown as Record<string, unknown> | null
    if (!result) return undefined
    return mapRunRow(result)
  }

  async listByWorkflow(workflowId: string) {
    const results = await this.db.prepare(`SELECT * FROM workflow_runs WHERE workflow_id = ?`).bind(workflowId).all() as unknown as { results: any[] }
    return (results.results || []).map((r) => mapRunRow(r))
  }

  async updateRun(id: string, updates: Partial<WorkflowRun>) {
    const existing = await this.getById(id)
    if (!existing) return undefined
    const fields: string[] = []
    const values: unknown[] = []
    for (const [k, v] of Object.entries(updates)) {
      if (k === 'workflowDefinitionSnapshot' || k === 'input' || k === 'payload') {
        fields.push(`${k} = ?`)
        values.push(v ? JSON.stringify(v) : null)
      } else {
        fields.push(`${k} = ?`)
        values.push(v)
      }
    }
    values.push(id)
    const sql = `UPDATE workflow_runs SET ${fields.join(', ')} WHERE id = ?`
    await this.db.prepare(sql).bind(...values).run()
    return this.getById(id)
  }

  async findIdempotencyKey(key: string) {
    const result = await this.db.prepare(`SELECT key, run_id AS runId, workflow_id AS workflowId, request_hash AS requestHash, created_at AS createdAt FROM idempotency_keys WHERE key = ?`).bind(key).first() as unknown as { key: string; runId: string; workflowId: string; requestHash: string; createdAt: string } | null
    if (!result) return undefined
    return {
      key: result.key,
      runId: result.runId,
      workflowId: result.workflowId,
      requestHash: result.requestHash,
      createdAt: result.createdAt,
    }
  }

  async createRunWithIdempotencyKey(key: string, requestHash: string, runData: any): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }> {
    const now = new Date().toISOString()
    const id = 'run_' + crypto.randomUUID()
    const snapshot = runData.workflowDefinitionSnapshot ? JSON.stringify(runData.workflowDefinitionSnapshot) : null
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null

    // Idempotency replay имеет приоритет над проверкой конфликта workflow:
    // повтор с тем же ключом возвращает существующий run без нового выполнения.
    if (key) {
      const existingKey = await this.findIdempotencyKey(key)
      if (existingKey) return { created: false, record: existingKey }
    }

    try {
      const wfStmt = await this.buildWorkflowInsertStatement(runData.workflowId, runData.workflowVersion, runData.workflowDefinitionSnapshot, now)
      await this.db.batch([
        wfStmt,
        this.db.prepare(
          `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, attempt, max_attempts)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now, runData.attempt ?? 0, runData.maxAttempts ?? 5),
        this.db.prepare(
          `INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at) VALUES (?, ?, ?, ?, ?)`
        ).bind(key, id, runData.workflowId, requestHash, now),
      ])

      return {
        created: true,
        run: {
          id,
          workflowId: runData.workflowId,
          workflowVersion: runData.workflowVersion,
          workflowDefinitionSnapshot: runData.workflowDefinitionSnapshot,
          status: 'queued',
          input: runData.input,
          steps: [],
          createdAt: now,
          attempt: runData.attempt ?? 0,
          maxAttempts: runData.maxAttempts ?? 5,
        },
      }
    } catch (err) {
      const record = await this.findIdempotencyKey(key)
      if (!record) throw err
      return { created: false, record }
    }
  }

  async createRunWithOutbox(key: string, requestHash: string, runData: { workflowId: string; workflowVersion: number; workflowDefinitionSnapshot?: any; input?: unknown; attempt?: number; maxAttempts?: number }, outboxPayload: unknown): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }> {
    const now = new Date().toISOString()
    const id = 'run_' + crypto.randomUUID()
    const outboxId = 'outbox_' + crypto.randomUUID()
    const snapshot = runData.workflowDefinitionSnapshot ? JSON.stringify(runData.workflowDefinitionSnapshot) : null
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null
    const payloadJson = JSON.stringify(outboxPayload)

    // Idempotency replay имеет приоритет: повтор с тем же ключом — существующий run.
    if (key) {
      const existingKey = await this.findIdempotencyKey(key)
      if (existingKey) return { created: false, record: existingKey }
    }

    const statements: any[] = [
      await this.buildWorkflowInsertStatement(runData.workflowId, runData.workflowVersion, runData.workflowDefinitionSnapshot, now),
      this.db.prepare(
        `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, attempt, max_attempts)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
      ).bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now, runData.attempt ?? 0, runData.maxAttempts ?? 5),
      this.db.prepare(
        `INSERT INTO outbox (id, run_id, payload, published, created_at, publish_attempts) VALUES (?, ?, ?, ?, ?, ?)`
      ).bind(outboxId, id, payloadJson, 0, now, 0),
    ]

    if (key) {
      statements.push(
        this.db.prepare(
          `INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at) VALUES (?, ?, ?, ?, ?)`
        ).bind(key, id, runData.workflowId, requestHash, now)
      )
    }

    try {
      await this.db.batch(statements)

      return {
        created: true,
        run: {
          id,
          workflowId: runData.workflowId,
          workflowVersion: runData.workflowVersion,
          workflowDefinitionSnapshot: runData.workflowDefinitionSnapshot,
          status: 'queued',
          input: runData.input,
          steps: [],
          createdAt: now,
          attempt: runData.attempt ?? 0,
          maxAttempts: runData.maxAttempts ?? 5,
        },
        outboxId,
      }
    } catch (err) {
      if (key) {
        const record = await this.findIdempotencyKey(key)
        if (!record) throw err
        return { created: false, record }
      }
      throw err
    }
  }

  async listUnpublishedOutbox(limit: number) {
    const results = await this.db.prepare(`SELECT * FROM outbox WHERE published = 0 ORDER BY created_at ASC LIMIT ?`).bind(limit).all() as unknown as { results: any[] }
    return (results.results || []).map((r) => mapOutboxRow(r))
  }

  async incrementPublishAttempts(id: string) {
    await this.db.prepare(`UPDATE outbox SET publish_attempts = publish_attempts + 1 WHERE id = ?`).bind(id).run()
  }

  async markOutboxPublished(id: string) {
    const result = await this.db.prepare(`UPDATE outbox SET published = 1, published_at = ?, dedupe_key = NULL WHERE id = ? AND published = 0`).bind(new Date().toISOString(), id).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async claimRun(runId: string, leaseToken: string, ttlMs: number): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    const now = new Date().toISOString()
    const leaseUntil = new Date(Date.now() + ttlMs).toISOString()
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET status = 'running', lease_token = ?, lease_until = ?, attempt = attempt + 1, started_at = ? WHERE id = ? AND (status = 'queued' OR (status = 'running' AND lease_until IS NOT NULL AND lease_until < ?)) AND attempt < max_attempts`
    ).bind(leaseToken, leaseUntil, now, runId, now).run()
    if ((result.meta?.changes ?? 0) === 0) return { ok: false }
    const run = await this.getById(runId)
    if (!run) return { ok: false }
    return { ok: true, run }
  }

  async completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo) {
    const run = await this.getById(runId)
    if (!run) return false
    if (run.status !== 'running') return false
    if (run.leaseToken !== leaseToken) return false
    if (run.leaseUntil && new Date(run.leaseUntil).getTime() <= new Date(now).getTime()) return false
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET status = ?, output = ?, error = ?, finished_at = ? WHERE id = ? AND status = 'running' AND lease_token = ? AND lease_until IS NOT NULL AND lease_until >= ?`
    ).bind(status, output ? JSON.stringify(output) : null, error ? JSON.stringify(error) : null, now, runId, leaseToken, now).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async updateRunWithLease(runId: string, leaseToken: string, updates: Partial<Pick<WorkflowRun, 'output' | 'error' | 'steps' | 'startedAt' | 'finishedAt' | 'attempt' | 'maxAttempts'>>): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    const run = await this.getById(runId)
    if (!run) return { ok: false }
    if (run.status !== 'running') return { ok: false }
    if (run.leaseToken !== leaseToken) return { ok: false }
    if (run.leaseUntil && new Date(run.leaseUntil).getTime() <= Date.now()) return { ok: false }

    const fields: string[] = []
    const values: unknown[] = []
    for (const [k, v] of Object.entries(updates)) {
      if (k === 'output' || k === 'error' || k === 'steps') {
        fields.push(`${k} = ?`)
        values.push(v ? JSON.stringify(v) : null)
      } else {
        fields.push(`${k} = ?`)
        values.push(v)
      }
    }
    const sql = `UPDATE workflow_runs SET ${fields.join(', ')} WHERE id = ? AND status = 'running' AND lease_token = ? AND (lease_until IS NULL OR lease_until > ?)`
    const result = await this.db.prepare(sql).bind(...values, runId, leaseToken).run()
    if ((result.meta?.changes ?? 0) === 0) return { ok: false }
    const updated = await this.getById(runId)
    if (!updated) return { ok: false }
    return { ok: true, run: updated }
  }

  async renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean> {
    const leaseUntil = new Date(new Date(now).getTime() + ttlMs).toISOString()
    const result = await this.db.prepare(
      `UPDATE workflow_runs
       SET lease_until = ?
       WHERE id = ?
         AND status = 'running'
         AND lease_token = ?
         AND lease_until IS NOT NULL
         AND lease_until >= ?`
    ).bind(leaseUntil, runId, leaseToken, now).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at, lease_token, lease_until, COALESCE(attempt, 0) as attempt, COALESCE(max_attempts, 5) as max_attempts
       FROM workflow_runs
       WHERE status = 'running' AND lease_until IS NOT NULL AND lease_until < ?
       ORDER BY lease_until ASC
       LIMIT ?`
    ).bind(now, limit).all()

    return (result.results as Array<Record<string, unknown>>).map((r) => mapRunRow(r))
  }

  async listStaleQueuedRuns(now: string, minAgeMs: number, cooldownMs: number, limit: number): Promise<WorkflowRun[]> {
    const nowMs = new Date(now).getTime()
    const ageCutoff = new Date(nowMs - minAgeMs).toISOString()
    const cooldownCutoff = new Date(nowMs - cooldownMs).toISOString()
    // queued + старый + есть опубликованный outbox + не в cooldown recovery
    const result = await this.db.prepare(
      `SELECT r.* FROM workflow_runs r
       WHERE r.status = 'queued'
         AND r.created_at < ?
         AND EXISTS (SELECT 1 FROM outbox o WHERE o.run_id = r.id AND o.published = 1)
         AND (r.last_queued_recovery_at IS NULL OR r.last_queued_recovery_at < ?)
       ORDER BY r.created_at ASC
       LIMIT ?`
    ).bind(ageCutoff, cooldownCutoff, limit).all()
    return (result.results as Array<Record<string, unknown>>).map((r) => mapRunRow(r))
  }

  async markQueuedRunRecovery(runId: string, now: string, cooldownMs: number): Promise<boolean> {
    // Атомарный guarded UPDATE: только queued и только если cooldown истёк
    const cooldownCutoff = new Date(new Date(now).getTime() - cooldownMs).toISOString()
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET last_queued_recovery_at = ?
       WHERE id = ? AND status = 'queued'
         AND (last_queued_recovery_at IS NULL OR last_queued_recovery_at < ?)`
    ).bind(now, runId, cooldownCutoff).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean> {
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET status = 'failed', finished_at = ?
       WHERE id = ? AND status = 'running' AND lease_until IS NOT NULL
         AND lease_until < ? AND attempt >= max_attempts`
    ).bind(now, runId, now).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean> {
    const id = 'box_' + crypto.randomUUID()
    const now = new Date().toISOString()
    const result = await this.db.prepare(
      `INSERT INTO outbox (id, run_id, payload, published, created_at, publish_attempts, dedupe_key)
       VALUES (?, ?, ?, 0, ?, 0, ?)
       ON CONFLICT(dedupe_key) DO NOTHING`
    ).bind(id, runId, JSON.stringify(payload), now, dedupeKey).run()
    return (result.meta?.changes ?? 0) > 0
  }
}

export { D1RunStorage }
