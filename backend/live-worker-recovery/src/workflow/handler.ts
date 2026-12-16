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
    // Повтор с тем же ключом и отпечатком: возвращаем сохранённый run без нового выполнения
    const existingRun = await storage.getById(record.runId)
    if (!existingRun) {
      return errorResponse('RUN_NOT_FOUND', `Run with id "${record.runId}" not found`, 500, true)
    }
    if (!isTerminalRunStatus(existingRun.status)) {
      // Результат запуска ещё не сохранён
      return successResponse(existingRun, 202)
    }
    return successResponse(existingRun, 200)
  }

  return successResponse({ runId: existing.run.id, outboxId: existing.outboxId, status: 'queued' }, 202)
}

export async function handleGetRun(request: Request, env: Env, storage: RunStorage): Promise<Response> {
  const { pathname } = new URL(request.url)
  const runId = pathname.split('/')[3]
  const run = await storage.getById(runId)
  if (!run) return errorResponse('RUN_NOT_FOUND', 'Run not found', 404, true)
  return successResponse(run)
}

export async function handleGetRunSteps(request: Request, env: Env, storage: RunStorage): Promise<Response> {
  const { pathname } = new URL(request.url)
  const runId = pathname.split('/')[3]
  const run = await storage.getById(runId)
  if (!run) return errorResponse('RUN_NOT_FOUND', 'Run not found', 404, true)
  return successResponse(run.steps || [])
}

function errorResponse(code: string, message: string, status: number, includeDetails: boolean): Response {
  return new Response(JSON.stringify({ error: { code, message } }), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function successResponse(data: any, status: number = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}
