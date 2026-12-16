import type { Env, WorkflowRun, WorkflowStatus } from './types'
import { RunStorage, TERMINAL_RUN_STATUSES } from './storage'
import { WorkflowDefinitionConflictError } from './d1-storage'

const IDEMPOTENCY_KEY_PATTERN = /^[A-Za-z0-9._:-]{1,255}$/

/**
 * Детерминированная канонизация JSON-значения: ключи объектов сортируются
 * рекурсивно, массивы сохраняют порядок. Одинаковые логические данные →
 * одинаковый hash независимо от порядка ключей.
 */
function canonicalize(value: unknown): string {
  if (value === null || typeof value !== 'object') {
    return JSON.stringify(value) ?? 'null'
  }
  if (Array.isArray(value)) {
    return '[' + value.map(canonicalize).join(',') + ']'
  }
  const obj = value as Record<string, unknown>
  const keys = Object.keys(obj).sort()
  return '{' + keys.map((k) => JSON.stringify(k) + ':' + canonicalize(obj[k])).join(',') + '}'
}

/** SHA-256 отпечаток запроса: workflow id + version + канонизированный input. */
async function computeRequestHash(workflowId: string, version: number, input: unknown): Promise<string> {
  const canonical = canonicalize({ workflowId, version, input })
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(canonical))
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('')
}

function isTerminalRunStatus(status: WorkflowStatus): boolean {
    return TERMINAL_RUN_STATUSES.has(status)
}

export async function handleCreateRun(request: Request, env: Env, storage: RunStorage): Promise<Response> {
  const { pathname } = new URL(request.url)
  const workflowId = pathname.split('/')[2]

  const idempotencyKeyHeader = request.headers.get('Idempotency-Key')
  let idempotencyKey: string | undefined
  if (idempotencyKeyHeader !== null) {
    const trimmed = idempotencyKeyHeader.trim()
    if (!IDEMPOTENCY_KEY_PATTERN.test(trimmed)) {
      return errorResponse('INVALID_IDEMPOTENCY_KEY', 'Idempotency-Key must be 1-255 chars of [A-Za-z0-9._:-]', 400, true)
    }
    idempotencyKey = trimmed
  }

  const body = await request.json() as { workflowDefinition?: any; input?: any }
  const { workflowDefinition, input } = body

  if (!workflowDefinition || !workflowDefinition.id) {
    return errorResponse('INVALID_WORKFLOW', 'Workflow definition is required', 400, true)
  }

  if (workflowDefinition.id !== workflowId) {
    return errorResponse('WORKFLOW_ID_MISMATCH', `Body workflowDefinition.id "${workflowDefinition.id}" does not match URL id "${workflowId}"`, 400, true)
  }

  const requestHash = await computeRequestHash(workflowId, workflowDefinition.version || 1, input)

  let existing
  try {
    existing = await storage.createRunWithOutbox(
      idempotencyKey || '',
      requestHash,
      {
        workflowId,
        workflowVersion: workflowDefinition.version || 1,
        workflowDefinitionSnapshot: workflowDefinition,
        input,
      },
      { workflowId, input },
    )
  } catch (err) {
    if (err instanceof WorkflowDefinitionConflictError) {
      return errorResponse('WORKFLOW_CONFLICT', err.message, 409, true)
    }
    throw err
  }

  if (existing.created === false) {
    const record = existing.record
    if (record.requestHash !== requestHash || record.workflowId !== workflowId) {
      return errorResponse('IDEMPOTENCY_KEY_CONFLICT', 'Idempotency-Key was already used with different request', 409, true)
    }
    // Повтор с тем же ключом и отпечатком: возвращаем сохранённый --- TRUNCATED --- 5,131 chars