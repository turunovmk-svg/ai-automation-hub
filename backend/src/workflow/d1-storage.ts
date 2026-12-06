/**
 * D1-based storage implementations for WorkflowStorage and RunStorage.
 *
 * These classes implement the same interfaces as InMemoryWorkflowStorage and
 * InMemoryRunStorage, but persist data to Cloudflare D1 instead of in-memory
 * Maps. They are designed to be swapped in at deployment time by providing
 * a D1Database binding via wrangler.toml.
 *
 * Usage:
 *   const storage = new D1WorkflowStorage(env.DB);
 *   const runStorage = new D1RunStorage(env.DB);
 *
 * All JSON values are serialized/deserialized using JSON.stringify/JSON.parse
 * since D1 does not support JSONB natively.
 */

import type { D1Database } from '@cloudflare/workers-types';
import type {
  WorkflowDefinition,
  CreateWorkflowRequest,
  UpdateWorkflowRequest,
  WorkflowListItem,
  WorkflowRun,
  WorkflowStepRun,
  OutboxRecord,
  WorkflowStatus,
  ErrorInfo,
} from './types.js';
import {
  WorkflowConflictError,
  type WorkflowStorage,
  type RunStorage,
  type IdempotencyRecord,
} from './storage.js';

/**
 * D1-backed implementation of WorkflowStorage.
 * All data is persisted to the D1 database named in wrangler.toml.
 */
export class D1WorkflowStorage implements WorkflowStorage {
  constructor(private db: D1Database) {}

  async list(): Promise<WorkflowListItem[]> {
    const result = await this.db.prepare(
      `SELECT id, name, version, created_at, updated_at FROM workflows ORDER BY created_at DESC`
    ).all();
    const rows = (result.results ?? []) as Array<{
      id: string;
      name: string;
      version: number;
      created_at: string;
      updated_at: string;
    }>;
    return rows.map(r => ({
      id: r.id,
      name: r.name,
      version: r.version,
      createdAt: r.created_at,
      updatedAt: r.updated_at,
    }));
  }

  async getById(id: string): Promise<WorkflowDefinition | undefined> {
    const result = await this.db.prepare(
      `SELECT id, name, version, definition, created_at, updated_at FROM workflows WHERE id = ?`
    ).bind(id).first();
    if (!result) return undefined;

    const definition = JSON.parse(result.definition as string) as {
      nodes: WorkflowDefinition['nodes'];
      connections: WorkflowDefinition['connections'];
    };

    return {
      id: result.id as string,
      name: result.name as string,
      version: result.version as number,
      nodes: definition.nodes,
      connections: definition.connections,
      createdAt: result.created_at as string,
      updatedAt: result.updated_at as string,
    };
  }

  async create(request: CreateWorkflowRequest): Promise<WorkflowDefinition> {
    const id = `wf_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const now = new Date().toISOString();
    const definition = JSON.stringify({
      nodes: request.nodes,
      connections: request.connections,
    });

    await this.db.prepare(
      `INSERT INTO workflows (id, name, version, definition, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?)`
    )
      .bind(id, request.name, 1, definition, now, now)
      .run();

    return {
      id,
      name: request.name,
      version: 1,
      nodes: request.nodes,
      connections: request.connections,
      createdAt: now,
      updatedAt: now,
    };
  }

  async update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined> {
    const existing = await this.getById(id);
    if (!existing) return undefined;

    const now = new Date().toISOString();
    const updated: WorkflowDefinition = {
      id: existing.id,
      name: request.name ?? existing.name,
      version: existing.version + 1,
      nodes: request.nodes ?? existing.nodes,
      connections: request.connections ?? existing.connections,
      createdAt: existing.createdAt,
      updatedAt: now,
    };
    const definition = JSON.stringify({
      nodes: updated.nodes,
      connections: updated.connections,
    });

    // Optimistic concurrency: обновляем только если версия в БД совпадает с прочитанной.
    const result = await this.db.prepare(
      `UPDATE workflows SET name = ?, version = ?, definition = ?, updated_at = ? WHERE id = ? AND version = ?`
    )
      .bind(updated.name, updated.version, definition, updated.updatedAt, id, existing.version)
      .run();

    if ((result.meta?.changes ?? 0) === 0) {
      // Запись не обновлена: либо она исчезла, либо версия изменилась (гонка).
      const current = await this.getById(id);
      if (!current) return undefined;
      throw new WorkflowConflictError(id, existing.version, current.version);
    }

    return updated;
  }
}

/**
 * D1-backed implementation of RunStorage.
 * All data is persisted to the D1 database named in wrangler.toml.
 */
export class D1RunStorage implements RunStorage {
  constructor(private db: D1Database) {}

  async create(runData: {
    workflowId: string;
    workflowVersion: number;
    workflowDefinitionSnapshot?: WorkflowDefinition;
    input?: unknown;
    attempt?: number;
    maxAttempts?: number;
  }): Promise<WorkflowRun> {
    const id = `run_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const now = new Date().toISOString();

    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.stringify(runData.workflowDefinitionSnapshot)
      : null;
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null;

    await this.db.prepare(
      `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, attempt, max_attempts)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now, runData.attempt ?? 0, runData.maxAttempts ?? 5)
      .run();

    return {
      id,
      workflowId: runData.workflowId,
      workflowVersion: runData.workflowVersion,
      workflowDefinitionSnapshot: runData.workflowDefinitionSnapshot,
      status: 'queued',
      input: runData.input,
      steps: [],
      createdAt: now,
    };
  }

  async findIdempotencyKey(key: string): Promise<IdempotencyRecord | undefined> {
    const result = await this.db.prepare(
      `SELECT key, run_id, workflow_id, request_hash, created_at FROM idempotency_keys WHERE key = ?`
    ).bind(key).first();

    if (!result) return undefined;

    return {
      key: result.key as string,
      runId: result.run_id as string,
      workflowId: result.workflow_id as string,
      requestHash: result.request_hash as string,
      createdAt: result.created_at as string,
    };
  }

  async createRunWithIdempotencyKey(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }> {
    // Резервирование ключа и создание run выполняются одной атомарной операцией.
    // PRIMARY KEY на idempotency_keys.key гарантирует, что только один
    // конкурентный запрос сможет вставить запись ключа.
    const now = new Date().toISOString();
    const id = `run_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.stringify(runData.workflowDefinitionSnapshot)
      : null;
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null;

    try {
      // batch() в D1 атомарен: либо обе записи (run + ключ), либо ни одной.
      // Порядок важен: сначала run (родитель), затем ключ — так как idempotency_keys.run_id
      // ссылается на workflow_runs(id) (FK), и при включённой проверке FK
      // вставка ключа раньше run была бы отвергнута.
      // При конфликте ключа (PRIMARY KEY) весь batch откатывается — run не остаётся.
      await this.db.batch([
        this.db.prepare(
          `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, attempt, max_attempts)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now, runData.attempt ?? 0, runData.maxAttempts ?? 5),
        this.db.prepare(
          `INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at) VALUES (?, ?, ?, ?, ?)`
        ).bind(key, id, runData.workflowId, requestHash, now),
      ]);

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
      };
    } catch (err) {
      // Ключ уже существует (constraint violation на PRIMARY KEY) —
      // проигравший конкурентный запрос читает существующую запись.
      // Если записи нет, сбой не связан с ключом (например, БД недоступна) —
      // пробрасываем исходную ошибку, не маскируя её под конфликт.
      const record = await this.findIdempotencyKey(key);
      if (!record) throw err;
      return { created: false, record };
    }
  }

  async createRunWithOutbox(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
    },
    outboxPayload: unknown
  ): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }> {
    // Run, ключ идемпотентности и запись outbox создаются одной атомарной
    // операцией db.batch(). Если любая часть не проходит, откатывается всё:
    // не остаётся run без outbox и не остаётся outbox без run.
    const now = new Date().toISOString();
    const id = `run_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const outboxId = `box_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.stringify(runData.workflowDefinitionSnapshot)
      : null;
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null;
    const payloadJson = JSON.stringify(outboxPayload);

    try {
      // Порядок важен: сначала run (родитель), затем idempotency_keys и outbox
      // (дети с FK на workflow_runs(id)).
      await this.db.batch([
        this.db.prepare(
          `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, attempt, max_attempts)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now, runData.attempt ?? 0, runData.maxAttempts ?? 5),
        this.db.prepare(
          `INSERT INTO idempotency_keys (key, run_id, workflow_id, request_hash, created_at) VALUES (?, ?, ?, ?, ?)`
        ).bind(key, id, runData.workflowId, requestHash, now),
        this.db.prepare(
          `INSERT INTO outbox (id, run_id, payload, published, created_at, publish_attempts)
           VALUES (?, ?, ?, ?, ?, ?)`
        ).bind(outboxId, id, payloadJson, 0, now, 0),
      ]);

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
      };
    } catch (err) {
      // Ключ уже существует (constraint violation на PRIMARY KEY) —
      // проигравший конкурентный запрос читает существующую запись.
      // Если записи нет, сбой не связан с ключом (например, БД недоступна) —
      // пробрасываем исходную ошибку, не маскируя её под конфликт.
      const record = await this.findIdempotencyKey(key);
      if (!record) throw err;
      return { created: false, record };
    }
  }

  async listUnpublishedOutbox(limit: number): Promise<OutboxRecord[]> {
    const result = await this.db.prepare(
      `SELECT id, run_id, payload, published, created_at, published_at, publish_attempts FROM outbox WHERE published = 0 ORDER BY created_at ASC LIMIT ?`
    ).bind(limit).all();

    const rows = (result.results ?? []) as Array<{
      id: string;
      run_id: string;
      payload: string;
      published: number;
      created_at: string;
      published_at: string | null;
      publish_attempts: number;
    }>;

    return rows.map(r => ({
      id: r.id,
      runId: r.run_id,
      payload: JSON.parse(r.payload),
      published: r.published === 1,
      createdAt: r.created_at,
      publishedAt: r.published_at ?? undefined,
      publishAttempts: r.publish_attempts,
    }));
  }

  async incrementPublishAttempts(id: string): Promise<void> {
    await this.db.prepare(
      `UPDATE outbox SET publish_attempts = publish_attempts + 1 WHERE id = ?`
    ).bind(id).run();
  }

  async markOutboxPublished(id: string): Promise<boolean> {
    const result = await this.db.prepare(
      `UPDATE outbox SET published = 1, published_at = ? WHERE id = ? AND published = 0`
    ).bind(new Date().toISOString(), id).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async claimRun(runId: string, leaseToken: string, now: string, leaseUntil: string): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    // Атомарный захват run: обновляем только если статус 'queued'
    // ИЛИ статус 'running' с истёкшей арендой, И attempt < max_attempts.
    const result = await this.db.prepare(
      `UPDATE workflow_runs
       SET status = 'running',
           lease_token = ?,
           lease_until = ?,
           attempt = attempt + 1,
           started_at = COALESCE(started_at, ?),
           last_recovery_at = NULL,
           finished_at = NULL
       WHERE id = ?
         AND (
           status = 'queued'
           OR (status = 'running' AND lease_until IS NOT NULL AND lease_until < ?)
         )
         AND attempt < max_attempts`
    ).bind(leaseToken, leaseUntil, now, runId, now).run();

    if ((result.meta?.changes ?? 0) === 0) {
      // Исчерпание попыток: переводим в failed ОДНИМ атомарным guarded UPDATE —
      // только нетерминальный run (queued/running) с attempt >= max_attempts.
      // Терминальные статусы (completed/failed/cancelled) не перезаписываются.
      await this.db.prepare(
        `UPDATE workflow_runs SET status = 'failed'
         WHERE id = ? AND status IN ('queued', 'running') AND attempt >= max_attempts`
      ).bind(runId).run();
      return { ok: false };
    }

    return this.getById(runId).then(run => run ? { ok: true, run } : { ok: false });
  }

  async completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean> {
    // Условное сохранение результата только если:
    // - run существует,
    // - статус 'running',
    // - lease_token совпадает с переданным,
    // - аренда ещё действует: lease_until >= now (строгая семантика аренды).
    const result = await this.db.prepare(
      `UPDATE workflow_runs
       SET status = ?,
           output = ?,
           error = ?,
           finished_at = ?
       WHERE id = ?
         AND status = 'running'
         AND lease_token = ?
         AND lease_until IS NOT NULL
         AND lease_until >= ?`
    ).bind(
      status,
      output !== undefined ? JSON.stringify(output) : null,
      error !== undefined ? JSON.stringify(error) : null,
      now,
      runId,
      leaseToken,
      now
    ).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean> {
    // Атомарное продление: один guarded UPDATE. Условия — status='running',
    // lease_token совпадает, аренда ещё не истекла (lease_until >= now).
    // Терминальные run и чужой токен не затрагиваются.
    const leaseUntil = new Date(new Date(now).getTime() + ttlMs).toISOString();
    const result = await this.db.prepare(
      `UPDATE workflow_runs
       SET lease_until = ?
       WHERE id = ?
         AND status = 'running'
         AND lease_token = ?
         AND lease_until IS NOT NULL
         AND lease_until >= ?`
    ).bind(leaseUntil, runId, leaseToken, now).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at, lease_token, lease_until, last_recovery_at, COALESCE(attempt, 0) as attempt, COALESCE(max_attempts, 5) as max_attempts
       FROM workflow_runs
       WHERE status = 'running' AND lease_until IS NOT NULL AND lease_until < ?
       ORDER BY lease_until ASC
       LIMIT ?`
    ).bind(now, limit).all();

    return (result.results as Array<Record<string, unknown>>).map((r) => ({
      id: r.id as string,
      workflowId: r.workflow_id as string,
      workflowVersion: r.workflow_version as number,
      workflowDefinitionSnapshot: r.workflow_definition_snapshot
        ? JSON.parse(r.workflow_definition_snapshot as string)
        : undefined,
      status: r.status as WorkflowStatus,
      input: r.input ? JSON.parse(r.input as string) : undefined,
      output: r.output ? JSON.parse(r.output as string) : undefined,
      error: r.error ? JSON.parse(r.error as string) : undefined,
      createdAt: r.created_at as string,
      startedAt: (r.started_at as string | null) ?? undefined,
      finishedAt: (r.finished_at as string | null) ?? undefined,
      leaseToken: (r.lease_token as string | null) ?? undefined,
      leaseUntil: (r.lease_until as string | null) ?? undefined,
      lastRecoveryAt: (r.last_recovery_at as string | null) ?? undefined,
      attempt: r.attempt as number,
      maxAttempts: r.max_attempts as number,
      steps: [],
    }));
  }

  async failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean> {
    // Один guarded UPDATE: только running + истёкшая аренда + исчерпаны попытки.
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET status = 'failed', finished_at = ?
       WHERE id = ? AND status = 'running' AND lease_until IS NOT NULL
         AND lease_until < ? AND attempt >= max_attempts`
    ).bind(now, runId, now).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean> {
    // INSERT ... ON CONFLICT(dedupe_key) DO NOTHING — идемпотентно по ключу.
    const id = `box_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const now = new Date().toISOString();
    const result = await this.db.prepare(
      `INSERT INTO outbox (id, run_id, payload, published, created_at, publish_attempts, dedupe_key)
       VALUES (?, ?, ?, 0, ?, 0, ?)
       ON CONFLICT(dedupe_key) DO NOTHING`
    ).bind(id, runId, JSON.stringify(payload), now, dedupeKey).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async markRecoveryAt(runId: string, now: string, olderThan?: string): Promise<boolean> {
    // Отметка ставится только один раз (last_recovery_at IS NULL) — это
    // взаимное исключение между конкурентными recovery-сканерами.
    // Если передан olderThan — отметка обновляется и когда она устарела
    // (истёкло окно cooldown), открывая новое окно.
    // Терминальные run не трогаем.
    const sql = olderThan === undefined
      ? `UPDATE workflow_runs SET last_recovery_at = ?
         WHERE id = ? AND last_recovery_at IS NULL
           AND status IN ('queued', 'running')`
      : `UPDATE workflow_runs SET last_recovery_at = ?
         WHERE id = ? AND (last_recovery_at IS NULL OR last_recovery_at <= ?)
           AND status IN ('queued', 'running')`;
    const result = olderThan === undefined
      ? await this.db.prepare(sql).bind(now, runId).run()
      : await this.db.prepare(sql).bind(now, runId, olderThan).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async clearRecoveryAt(runId: string, markedAt: string): Promise<boolean> {
    // Компенсация: снимаем ТОЛЬКО свою отметку (last_recovery_at = markedAt).
    // Если между mark и сбоем произошёл новый claim (last_recovery_at = NULL),
    // условие не совпадает → чужая отметка не затрагивается.
    const result = await this.db.prepare(
      `UPDATE workflow_runs SET last_recovery_at = NULL
       WHERE id = ? AND last_recovery_at = ?`
    ).bind(runId, markedAt).run();

    return (result.meta?.changes ?? 0) > 0;
  }

  async getById(id: string): Promise<WorkflowRun | undefined> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at, lease_token, lease_until, last_recovery_at, COALESCE(attempt, 0) as attempt, COALESCE(max_attempts, 5) as max_attempts FROM workflow_runs WHERE id = ?`
    ).bind(id).first();

    if (!result) return undefined;

    const steps = await this.listSteps(id);

    return {
      id: result.id as string,
      workflowId: result.workflow_id as string,
      workflowVersion: result.workflow_version as number,
      workflowDefinitionSnapshot: result.workflow_definition_snapshot
        ? JSON.parse(result.workflow_definition_snapshot as string)
        : undefined,
      status: result.status as 'queued' | 'running' | 'completed' | 'failed' | 'cancelled',
      input: result.input ? JSON.parse(result.input as string) : undefined,
      output: result.output ? JSON.parse(result.output as string) : undefined,
      error: result.error ? JSON.parse(result.error as string) : undefined,
      createdAt: result.created_at as string,
      startedAt: result.started_at as string | undefined,
      finishedAt: result.finished_at as string | undefined,
      leaseToken: result.lease_token as string | undefined,
      leaseUntil: result.lease_until as string | undefined,
      lastRecoveryAt: (result.last_recovery_at as string | null) ?? undefined,
      attempt: result.attempt as number,
      maxAttempts: result.max_attempts as number,
      steps,
    };
  }

  async listByWorkflow(workflowId: string): Promise<WorkflowRun[]> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at, lease_token, lease_until, COALESCE(attempt, 0) as attempt, COALESCE(max_attempts, 5) as max_attempts FROM workflow_runs WHERE workflow_id = ? ORDER BY created_at DESC`
    ).bind(workflowId).all();

    const runs: WorkflowRun[] = (result.results as Array<{
      id: string;
      workflow_id: string;
      workflow_version: number;
      workflow_definition_snapshot: string | null;
      input: string | null;
      output: string | null;
      error: string | null;
      status: string;
      created_at: string;
      started_at: string | null;
      finished_at: string | null;
      lease_token: string | null;
      lease_until: string | null;
      last_recovery_at: string | null;
      attempt: number;
      max_attempts: number;
    }>).map(r => ({
      id: r.id,
      workflowId: r.workflow_id,
      workflowVersion: r.workflow_version,
      workflowDefinitionSnapshot: r.workflow_definition_snapshot
        ? JSON.parse(r.workflow_definition_snapshot)
        : undefined,
      input: r.input ? JSON.parse(r.input) : undefined,
      output: r.output ? JSON.parse(r.output) : undefined,
      error: r.error ? JSON.parse(r.error) : undefined,
      status: r.status as 'queued' | 'running' | 'completed' | 'failed' | 'cancelled',
      createdAt: r.created_at,
      startedAt: r.started_at as string | undefined,
      finishedAt: r.finished_at as string | undefined,
      leaseToken: r.lease_token ?? undefined,
      leaseUntil: r.lease_until ?? undefined,
      attempt: r.attempt,
      maxAttempts: r.max_attempts,
      steps: [],
    }));

    for (const run of runs) {
      run.steps = await this.listSteps(run.id);
    }

    return runs;
  }

  async updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined> {
    const existing = await this.getById(id);
    if (!existing) return undefined;

    // Terminal guard (уровень приложения): у терминального run нельзя МЕНЯТЬ результат.
    // Re-assert тех же значений допустим (replay идемпотентности).
    const TERMINAL = new Set(['completed', 'failed', 'cancelled']);
    if (TERMINAL.has(existing.status)) {
      const changesTerminalState = ['status', 'output', 'error', 'finishedAt'].some((f) => {
        const incoming = (updates as Record<string, unknown>)[f];
        if (incoming === undefined) return false;
        const current = (existing as unknown as Record<string, unknown>)[f];
        return JSON.stringify(incoming) !== JSON.stringify(current);
      });
      if (changesTerminalState) return undefined;
    }

    const updatesToApply: Record<string, unknown> = {};
    if (updates.status !== undefined) updatesToApply.status = updates.status;
    if (updates.output !== undefined) updatesToApply.output = JSON.stringify(updates.output);
    if (updates.error !== undefined) updatesToApply.error = JSON.stringify(updates.error);
    if (updates.startedAt !== undefined) updatesToApply.started_at = updates.startedAt;
    if (updates.finishedAt !== undefined) updatesToApply.finished_at = updates.finishedAt;
    if (updates.attempt !== undefined) updatesToApply.attempt = updates.attempt;
    if (updates.maxAttempts !== undefined) updatesToApply.max_attempts = updates.maxAttempts;
    if (updates.leaseToken !== undefined) updatesToApply.lease_token = updates.leaseToken;
    if (updates.leaseUntil !== undefined) updatesToApply.lease_until = updates.leaseUntil;

    // Собираем операции в атомарную группу batch()
    const statements: Array<ReturnType<typeof this.db.prepare>> = [];

    const keys = Object.keys(updatesToApply);
    let guardedRunUpdate = false;
    let runUpdateIndex = -1;
    if (keys.length > 0) {
      runUpdateIndex = statements.length;
      // Terminal guard на уровне SQL: если обновляем защищённые поля — только для нетерминального run.
      const touchesGuarded = keys.some((k) => k === 'status' || k === 'output' || k === 'error' || k === 'finished_at');
      // SQL-guard нужен только для защиты от гонки (run стал терминальным после getById).
      // Если на чтении run уже терминальный и значения не меняются — re-assert допустим.
      const applySqlGuard = touchesGuarded && !TERMINAL.has(existing.status);
      if (applySqlGuard) guardedRunUpdate = true;
      const where = applySqlGuard
        ? `WHERE id = ? AND status NOT IN ('completed', 'failed', 'cancelled')`
        : `WHERE id = ?`;
      statements.push(
        this.db.prepare(
          `UPDATE workflow_runs SET ${keys.map(k => `${k} = ?`).join(', ')} ${where}`
        ).bind(...Object.values(updatesToApply), id)
      );
    }

    // Заменяем полный список шагов: удаляем старые, вставляем новые
    if (updates.steps !== undefined) {
      statements.push(
        this.db.prepare(`DELETE FROM workflow_run_steps WHERE run_id = ?`).bind(id)
      );

      for (const step of updates.steps) {
        statements.push(
          this.db.prepare(
            `INSERT INTO workflow_run_steps (id, run_id, node_id, status, attempt, input, output, error, started_at, finished_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
          ).bind(
            step.id,
            id,
            step.nodeId,
            step.status,
            step.attempt,
            step.input !== undefined ? JSON.stringify(step.input) : null,
            step.output !== undefined ? JSON.stringify(step.output) : null,
            step.error !== undefined ? JSON.stringify(step.error) : null,
            step.startedAt ?? null,
            step.finishedAt ?? null
          )
        );
      }
    }

    // Выполняем все операции атомарно через batch()
    let batchResult: any = undefined;
    if (statements.length > 0) {
      batchResult = await this.db.batch(statements);
    }

    // Terminal-guard: если run стал терминальным между чтением и UPDATE
    // (гонка), SQL-guard не дал UPDATE примениться → операция отклонена.
    if (guardedRunUpdate && runUpdateIndex >= 0) {
      const changes = batchResult?.results?.[runUpdateIndex]?.meta?.changes;
      if (typeof changes === 'number') {
        if (changes === 0) {
          return undefined;
        }
      } else {
        // Адаптер не отдаёт meta — определяем результат по фактическому чтению:
        // если run терминальный и его статус отличается от запрошенного,
        // обновление не применилось (гонка проиграна).
        const current = await this.getById(id);
        if (current && TERMINAL.has(current.status) && current.status !== updates.status) {
          return undefined;
        }
        return current;
      }
    }

    return this.getById(id);
  }

  async createRunStep(runId: string, nodeId: string, input?: unknown): Promise<WorkflowStepRun> {
    const id = `step_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const now = new Date().toISOString();

    await this.db.prepare(
      `INSERT INTO workflow_run_steps (id, run_id, node_id, status, attempt, input, started_at)
       VALUES (?, ?, ?, 'running', 1, ?, ?, ?)`
    )
      .bind(id, runId, nodeId, input ? JSON.stringify(input) : null, now)
      .run();

    return {
      id,
      runId,
      nodeId,
      status: 'running',
      attempt: 1,
      input,
      startedAt: now,
    };
  }

  async updateStep(runId: string, nodeId: string, updates: {
    status?: import('./types.js').StepRunStatus;
    output?: unknown;
    error?: { code: string; message: string; retryable: boolean };
    finishedAt?: string;
  }): Promise<WorkflowStepRun | undefined> {
    const existing = await this.db.prepare(
      `SELECT id, run_id, node_id, status, attempt, input, output, error, started_at, finished_at FROM workflow_run_steps WHERE run_id = ? AND node_id = ?`
    ).bind(runId, nodeId).first();

    if (!existing) return undefined;

    const updatesToApply: Record<string, unknown> = {};
    if (updates.status !== undefined) updatesToApply.status = updates.status;
    if (updates.output !== undefined) updatesToApply.output = JSON.stringify(updates.output);
    if (updates.error !== undefined) updatesToApply.error = JSON.stringify(updates.error);
    if (updates.finishedAt !== undefined) updatesToApply.finished_at = updates.finishedAt;

    const keys = Object.keys(updatesToApply);
    if (keys.length === 0) return this.getStep(runId, nodeId);

    await this.db.prepare(
      `UPDATE workflow_run_steps SET ${keys.map(k => `${k} = ?`).join(', ')} WHERE run_id = ? AND node_id = ?`
    )
      .bind(...Object.values(updatesToApply), runId, nodeId)
      .run();

    return this.getStep(runId, nodeId);
  }

  async getStep(runId: string, nodeId: string): Promise<WorkflowStepRun | undefined> {
    const result = await this.db.prepare(
      `SELECT id, run_id, node_id, status, attempt, input, output, error, started_at, finished_at FROM workflow_run_steps WHERE run_id = ? AND node_id = ?`
    ).bind(runId, nodeId).first();

    if (!result) return undefined;

    return {
      id: result.id as string,
      runId: result.run_id as string,
      nodeId: result.node_id as string,
      status: result.status as import('./types.js').StepRunStatus,
      attempt: result.attempt as number,
      input: result.input ? JSON.parse(result.input as string) : undefined,
      output: result.output ? JSON.parse(result.output as string) : undefined,
      error: result.error ? JSON.parse(result.error as string) : undefined,
      startedAt: result.started_at as string | undefined,
      finishedAt: result.finished_at as string | undefined,
    };
  }

  async listSteps(runId: string): Promise<WorkflowStepRun[]> {
    const result = await this.db.prepare(
      `SELECT id, run_id, node_id, status, attempt, input, output, error, started_at, finished_at FROM workflow_run_steps WHERE run_id = ? ORDER BY started_at, id`
    ).bind(runId).all();

    return (result.results as Array<{
      id: string;
      run_id: string;
      node_id: string;
      status: string;
      attempt: number;
      input: string | null;
      output: string | null;
      error: string | null;
      started_at: string | null;
      finished_at: string | null;
    }>).map(r => ({
      id: r.id,
      runId: r.run_id,
      nodeId: r.node_id,
      status: r.status as import('./types.js').StepRunStatus,
      attempt: r.attempt,
      input: r.input ? JSON.parse(r.input) : undefined,
      output: r.output ? JSON.parse(r.output) : undefined,
      error: r.error ? JSON.parse(r.error) : undefined,
      startedAt: r.started_at as string | undefined,
      finishedAt: r.finished_at as string | undefined,
    }));
  }
}