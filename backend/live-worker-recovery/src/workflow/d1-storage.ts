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
      .prepare(`SELECT  --- TRUNCATED --- 19,478 chars