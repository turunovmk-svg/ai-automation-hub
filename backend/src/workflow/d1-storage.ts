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
  }): Promise<WorkflowRun> {
    const id = `run_${Date.now()}_${crypto.randomUUID().slice(0, 8)}`;
    const now = new Date().toISOString();

    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.stringify(runData.workflowDefinitionSnapshot)
      : null;
    const inputJson = runData.input !== undefined ? JSON.stringify(runData.input) : null;

    await this.db.prepare(
      `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now)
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
      // Порядок важен: сначала run, затем ключ — так как idempotency_keys.run_id
      // ссылается на workflow_runs(id) (FK), и при включённой проверке FK
      // вставка ключа раньше run была бы отвергнута.
      // При конфликте ключа (PRIMARY KEY) весь batch откатывается — run не остаётся.
      await this.db.batch([
        this.db.prepare(
          `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at)
           VALUES (?, ?, ?, ?, ?, ?, ?)`
        ).bind(id, runData.workflowId, runData.workflowVersion, snapshot, inputJson, 'queued', now),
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

  async getById(id: string): Promise<WorkflowRun | undefined> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at FROM workflow_runs WHERE id = ?`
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
      steps,
    };
  }

  async listByWorkflow(workflowId: string): Promise<WorkflowRun[]> {
    const result = await this.db.prepare(
      `SELECT id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at FROM workflow_runs WHERE workflow_id = ? ORDER BY created_at DESC`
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
      startedAt: r.started_at ?? undefined,
      finishedAt: r.finished_at ?? undefined,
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

    const updatesToApply: Record<string, unknown> = {};
    if (updates.status !== undefined) updatesToApply.status = updates.status;
    if (updates.output !== undefined) updatesToApply.output = JSON.stringify(updates.output);
    if (updates.error !== undefined) updatesToApply.error = JSON.stringify(updates.error);
    if (updates.startedAt !== undefined) updatesToApply.started_at = updates.startedAt;
    if (updates.finishedAt !== undefined) updatesToApply.finished_at = updates.finishedAt;

    // Собираем операции в атомарную группу batch()
    const statements: Array<ReturnType<typeof this.db.prepare>> = [];

    const keys = Object.keys(updatesToApply);
    if (keys.length > 0) {
      statements.push(
        this.db.prepare(
          `UPDATE workflow_runs SET ${keys.map(k => `${k} = ?`).join(', ')} WHERE id = ?`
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
    if (statements.length > 0) {
      await this.db.batch(statements);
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