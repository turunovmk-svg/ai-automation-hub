import type {
  HealthResponse,
  WorkflowRequest,
  WorkflowResponse,
} from './types'
import type { Env } from './env'
import type { D1Database } from '@cloudflare/workers-types'
import type {
  WorkflowDefinition,
  CreateWorkflowRequest,
  UpdateWorkflowRequest,
  WorkflowListItem,
  WorkflowRun,
  WorkflowStatus,
  CreateRunRequest,
} from './workflow/types'
import {
  InMemoryWorkflowStorage,
  WorkflowConflictError,
  WorkflowStorage,
  RunStorage,
  InMemoryRunStorage,
} from './workflow/storage.js'
import {
  D1WorkflowStorage,
  D1RunStorage,
} from './workflow/d1-storage.js'
import {
  validateCreateWorkflowRequest,
  type ValidationError,
} from './workflow/validation.js'
import { executeWorkflow } from './workflow/engine.js'
import { OutboxPublisher } from './workflow/publisher.js'
import type { WorkflowQueueMessage } from './workflow/types.js'
import {
  errorResponse,
  successResponse,
  readJsonBody,
  isJsonContentType,
} from './workflow/api-types.js'

// In-memory idempotency store (local dev only; production uses D1/KV)
const idempotencyStore = new Map<string, { workflowId: string; status: string }>()

// In-memory workflow executions (local dev only; production uses D1)
const workflowExecutions = new Map<string, any>()

// Зависимости запроса: реализации хранилищ workflow и запусков.
export interface Storages {
  workflowStorage: WorkflowStorage
  runStorage: RunStorage
}

// Единое in-memory состояние для локального/тестового режима (env без DB).
// Создаётся один раз на модуль, чтобы запросы с env={} видели общие данные.
// ОГРАНИЧЕНИЕ: данные теряются при перезапуске Worker.
const memoryStorages: Storages = {
  workflowStorage: new InMemoryWorkflowStorage(),
  runStorage: new InMemoryRunStorage(),
}

// Выбор хранилищ определяется env каждого запроса (без кэширования по первому env):
// - env.DB предоставлен → D1-адаптеры поверх этого binding;
// - env.DB отсутствует → общие in-memory экземпляры.
// D1-адаптеры — stateless-обёртки над env.DB, поэтому создание на запрос не смешивает данные.
function resolveStorages(env: Env): Storages {
  const db = (env as { DB?: D1Database }).DB
  if (db) {
    return {
      workflowStorage: new D1WorkflowStorage(db),
      runStorage: new D1RunStorage(db),
    }
  }
  return memoryStorages
}

// TestWorkflow is imported dynamically so that the module can be loaded
// in Node.js test environments without the cloudflare:workers module.
// In Cloudflare production, this resolves to the real WorkflowEntrypoint class.
let TestWorkflow: any = undefined

void (async () => {
  try {
    const mod = await import('./workflows/testWorkflow.js')
    TestWorkflow = mod.TestWorkflow
  } catch {
    // TestWorkflow not available in this environment (e.g., Node.js tests)
    TestWorkflow = undefined
  }
})()

/**
 * Формирует ответ 405 Method Not Allowed с указанием допустимых методов.
 */
function methodNotAllowed(allowedMethods: string[]): Response {
  return errorResponse(
    'METHOD_NOT_ALLOWED',
    `Method not allowed. Allowed: ${allowedMethods.join(', ')}`,
    405,
    false
  )
}

/**
 * Обрабатывает запросы к /workflows (список и создание).
 */
async function handleWorkflowsCollection(
  request: Request,
  storages: Storages,
  ownerId?: string
): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const list = await storages.workflowStorage.list(ownerId)
    return successResponse({ workflows: list }, 200)
  }

  if (method === 'POST') {
    if (!isJsonContentType(request)) {
      return errorResponse(
        'INVALID_CONTENT_TYPE',
        'Content-Type must be application/json',
        400,
        false
      )
    }

    const bodyResult = await readJsonBody(request)
    if ('error' in bodyResult) {
      return bodyResult.error
    }

    const validation = validateCreateWorkflowRequest(
      bodyResult.data as { name?: unknown; nodes?: unknown; connections?: unknown }
    )
    if (!validation.valid) {
      const first = validation.errors[0]
      return errorResponse(
        first.code,
        first.message,
        400,
        false
      )
    }

    const definition = await storages.workflowStorage.create(bodyResult.data as CreateWorkflowRequest, ownerId)
    return successResponse(definition, 201)
  }

  return methodNotAllowed(['GET', 'POST'])
}

/**
 * Обрабатывает запросы к /workflows/:id (получение и обновление).
 */
async function handleWorkflowById(
  request: Request,
  storages: Storages,
  id: string,
  ownerId?: string
): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const definition = await storages.workflowStorage.getById(id, ownerId)
    if (!definition) {
      return errorResponse(
        'WORKFLOW_NOT_FOUND',
        `Workflow with id "${id}" not found`,
        404,
        false
      )
    }
    return successResponse(definition, 200)
  }

  if (method === 'PUT') {
    if (!isJsonContentType(request)) {
      return errorResponse(
        'INVALID_CONTENT_TYPE',
        'Content-Type must be application/json',
        400,
        false
      )
    }

    const bodyResult = await readJsonBody(request)
    if ('error' in bodyResult) {
      return bodyResult.error
    }

    const existing = await storages.workflowStorage.getById(id, ownerId)
    if (!existing) {
      return errorResponse(
        'WORKFLOW_NOT_FOUND',
        `Workflow with id "${id}" not found`,
        404,
        false
      )
    }

    const bodyData = bodyResult.data as Record<string, unknown>

    // Валидируем обновлённое определение
    const merged: CreateWorkflowRequest = {
      name: (bodyData.name as string) ?? existing.name,
      nodes: (bodyData.nodes as WorkflowDefinition['nodes']) ?? existing.nodes,
      connections: (bodyData.connections as WorkflowDefinition['connections']) ??
        existing.connections,
    }

    const validation = validateCreateWorkflowRequest(merged)
    if (!validation.valid) {
      const first = validation.errors[0]
      return errorResponse(
        first.code,
        first.message,
        400,
        false
      )
    }

    let updated
    try {
      updated = await storages.workflowStorage.update(id, {
        name: merged.name,
        nodes: merged.nodes,
        connections: merged.connections,
      }, ownerId)
    } catch (error) {
      // Ожидаемый конфликт версий — не 500: клиент должен перечитать и повторить осознанно.
      if (error instanceof WorkflowConflictError) {
        return errorResponse(
          'WORKFLOW_VERSION_CONFLICT',
          `Workflow "${id}" was modified by another request. Re-read it and retry.`,
          409,
          false
        )
      }
      throw error
    }

    if (!updated) {
      return errorResponse(
        'WORKFLOW_NOT_FOUND',
        `Workflow with id "${id}" not found`,
        404,
        false
      )
    }

    return successResponse(updated, 200)
  }

  return methodNotAllowed(['GET', 'PUT'])
}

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

const IDEMPOTENCY_KEY_PATTERN = /^[A-Za-z0-9._:-]{1,255}$/

/** Статусы запуска, для которых результат уже сохранён окончательно. */
const TERMINAL_RUN_STATUSES: ReadonlySet<WorkflowStatus> = new Set([
  'completed',
  'failed',
  'cancelled',
])

function isTerminalRunStatus(status: WorkflowStatus): boolean {
  return TERMINAL_RUN_STATUSES.has(status)
}

/**
 * Обрабатывает запросы к /workflows/:id/runs (создание запуска).
 */
async function handleCreateRun(
  request: Request,
  storages: Storages,
  workflowId: string,
  ownerId?: string,
  queue?: { send(message: WorkflowQueueMessage): Promise<void> }
): Promise<Response> {
  const method = request.method

  if (method !== 'POST') {
    return methodNotAllowed(['POST'])
  }

  if (!isJsonContentType(request)) {
    return errorResponse(
      'INVALID_CONTENT_TYPE',
      'Content-Type must be application/json',
      400,
      false
    )
  }

  // Idempotency-Key: опциональная защита от повторных POST.
  // Валидируем заголовок сразу: некорректный ключ — ошибка конверта запроса,
  // независимо от существования workflow и корректности тела.
  const idempotencyKeyHeader = request.headers.get('Idempotency-Key')
  let idempotencyKey: string | undefined
  if (idempotencyKeyHeader !== null) {
    const trimmed = idempotencyKeyHeader.trim()
    if (!IDEMPOTENCY_KEY_PATTERN.test(trimmed)) {
      return errorResponse(
        'INVALID_IDEMPOTENCY_KEY',
        'Idempotency-Key must be 1-255 chars of [A-Za-z0-9._:-]',
        400,
        false
      )
    }
    idempotencyKey = trimmed
  }

  const bodyResult = await readJsonBody(request)
  if ('error' in bodyResult) {
    return bodyResult.error
  }

  const bodyData = bodyResult.data as Record<string, unknown>

  // Проверяем существование workflow
  const existing = await storages.workflowStorage.getById(workflowId, ownerId)
  if (!existing) {
    return errorResponse(
      'WORKFLOW_NOT_FOUND',
      `Workflow with id "${workflowId}" not found`,
      404,
      false
    )
  }

  // Валидируем определение workflow перед запуском
  const validation = validateCreateWorkflowRequest({
    name: existing.name,
    nodes: existing.nodes,
    connections: existing.connections,
  })
  if (!validation.valid) {
    const first = validation.errors[0]
    return errorResponse(
      first.code,
      first.message,
      400,
      false
    )
  }

  const requestHash = await computeRequestHash(existing.id, existing.version, bodyData.input)

  if (queue) {
    const dispatchKey = idempotencyKey ?? `auto-${crypto.randomUUID()}`
    const attempt = await storages.runStorage.createRunWithOutbox(dispatchKey, requestHash, {
      workflowId: existing.id, workflowVersion: existing.version,
      workflowDefinitionSnapshot: existing, input: bodyData.input, ownerId,
    }, { type: 'workflow.run' })
    if (!attempt.created) {
      const record = attempt.record
      if (record.requestHash !== requestHash || record.workflowId !== existing.id) return errorResponse('IDEMPOTENCY_KEY_CONFLICT', 'Idempotency-Key was already used with different request', 409, false)
      const prior = await storages.runStorage.getById(record.runId, ownerId)
      if (!prior) return errorResponse('RUN_NOT_FOUND', 'Idempotent run record has no accessible run', 500, false)
      return successResponse(prior, isTerminalRunStatus(prior.status) ? 200 : 202)
    }
    try {
      await new OutboxPublisher(storages.runStorage, async payload => {
        const message = payload as WorkflowQueueMessage
        if (!message || typeof message.runId !== 'string' || !message.runId) throw new Error('Invalid workflow queue payload')
        await queue.send(message)
      }, 1).publishBatch(1)
    } catch { /* Scheduled outbox publisher retries failed delivery. */ }
    return successResponse(attempt.run, 202)
  }

  let run: WorkflowRun
  if (idempotencyKey) {
    // Атомарное резервирование ключа + создание run (или чтение существующей записи)
    const attempt = await storages.runStorage.createRunWithIdempotencyKey(idempotencyKey, requestHash, {
      workflowId: existing.id,
      workflowVersion: existing.version,
      workflowDefinitionSnapshot: existing,
      input: bodyData.input,
      ownerId,
    })
    if (!attempt.created) {
      const record = attempt.record
      if (record.requestHash !== requestHash || record.workflowId !== existing.id) {
        return errorResponse(
          'IDEMPOTENCY_KEY_CONFLICT',
          'Idempotency-Key was already used with different request',
          409,
          false
        )
      }
      // Повтор с тем же ключом и отпечатком: возвращаем сохранённый run без нового выполнения
      const existingRun = await storages.runStorage.getById(record.runId, ownerId)
      if (!existingRun) {
        return errorResponse(
          'RUN_NOT_FOUND',
          `Run with id "${record.runId}" not found`,
          500,
          false
        )
      }
      if (!isTerminalRunStatus(existingRun.status)) {
        // Результат запуска ещё не сохранён: либо запуск ещё выполняется,
        // либо сохранение результата завершилось сбоем и сбой не удалось
        // зафиксировать терминально. 200 здесь означал бы «результат готов»,
        // что неверно. Клиент должен повторить запрос позже (заголовок
        // Idempotency-Key тот же) или проверить состояние через GET /runs/:id.
        return successResponse(existingRun, 202)
      }
      return successResponse(existingRun, 200)
    }
    run = attempt.run
  } else {
    // Создаём запуск со статусом 'queued' и снимком определения
    run = await storages.runStorage.create({
      workflowId: existing.id,
      workflowVersion: existing.version,
      workflowDefinitionSnapshot: existing,
      input: bodyData.input,
      ownerId,
    })
  }

  // Переводим run в статус 'running' перед началом исполнения.
  const runningAt = new Date().toISOString()
  try {
    await storages.runStorage.updateRun(run.id, {
      status: 'running',
      startedAt: runningAt,
    }, ownerId)
  } catch {
    // Не удалось сохранить статус 'running'. Не запускаем исполнение,
    // чтобы не допустить ложного ответа об успешном выполнении.
    // Пытаемся компенсировать: пометить run терминальным 'failed',
    // чтобы повторный запрос не видел зависший 'queued' навсегда.
    try {
      await storages.runStorage.updateRun(run.id, {
        status: 'failed',
        error: {
          code: 'RUN_STATUS_UPDATE_FAILED',
          message: 'Не удалось перевести запуск в статус running',
          retryable: true,
        },
        finishedAt: new Date().toISOString(),
      }, ownerId)
    } catch {
      // Компенсация тоже не удалась — run остаётся в нетерминальном
      // состоянии (queued). Повторный запрос получит 202, а не ложный 200.
    }
    return errorResponse(
      'RUN_STATUS_UPDATE_FAILED',
      'Не удалось перевести запуск в статус running',
      500,
      false
    )
  }

  // Выполняем workflow синхронно (в текущей среде нет фонового исполнителя)
  const executedRun = await executeWorkflow(existing, run)

  // Сохраняем обновлённый запуск
  let updatedRun: WorkflowRun | undefined
  try {
    updatedRun = await storages.runStorage.updateRun(executedRun.id, {
      status: executedRun.status,
      output: executedRun.output,
      error: executedRun.error,
      startedAt: executedRun.startedAt,
      finishedAt: executedRun.finishedAt,
      steps: executedRun.steps,
    }, ownerId)
  } catch {
    // Известный сбой сохранения результата: выполнение run'а уже закончилось,
    // но статус/вывод/шаги не записались. Записываем терминальный статус
    // «failed» с кодом ошибки, который чётко отличает сбой сохранения от
    // ошибки выполнения workflow (коды INVALID_CONFIG, STEP_ERROR и т.п.).
    try {
      await storages.runStorage.updateRun(run.id, {
        status: 'failed',
        error: {
          code: 'RESULT_PERSIST_FAILED',
          message: 'Run execution finished but its result could not be persisted',
          retryable: true,
        },
        finishedAt: new Date().toISOString(),
      }, ownerId)
    } catch {
      // Компенсирующая запись тоже не удалась — безопасность обеспечивается
      // тем, что повторный запрос не отдаёт 200 для незавершённого run (см. выше).
    }
    // Исходный запрос по-прежнему возвращает 500.
    throw new Error('run result persistence failed')
  }

  if (!updatedRun) {
    return errorResponse(
      'RUN_NOT_FOUND',
      `Run with id "${run.id}" not found after execution`,
      500,
      false
    )
  }

  return successResponse(updatedRun, 200)
}

/**
 * Обрабатывает запросы к /runs/:id (получение состояния запуска).
 */
async function handleGetRun(
  request: Request,
  storages: Storages,
  runId: string,
  ownerId?: string
): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await storages.runStorage.getById(runId, ownerId)
  if (!run) {
    return errorResponse(
      'RUN_NOT_FOUND',
      `Run with id "${runId}" not found`,
      404,
      false
    )
  }

  return successResponse(run, 200)
}

/**
 * Обрабатывает запросы к /runs/:id/steps (получение шагов запуска).
 */
async function handleGetRunSteps(
  request: Request,
  storages: Storages,
  runId: string,
  ownerId?: string
): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await storages.runStorage.getById(runId, ownerId)
  if (!run) {
    return errorResponse(
      'RUN_NOT_FOUND',
      `Run with id "${runId}" not found`,
      404,
      false
    )
  }

  return successResponse(run.steps, 200)
}

// Строгий allowlist стандартных имён классов ошибок для логов.
// Любое другое (в т.ч. выглядящее как валидное слово, но не из списка) → 'UnknownError'.
const SAFE_ERROR_NAMES: ReadonlySet<string> = new Set([
  'Error',
  'TypeError',
  'RangeError',
  'ReferenceError',
  'SyntaxError',
  'URIError',
  'EvalError',
  'AggregateError',
])

// Безопасное имя класса ошибки для логов: только точное совпадение с allowlist,
// чтобы в логи не попадали произвольные данные из error.name/message.
function safeErrorName(error: unknown): string {
  const name = error instanceof Error ? error.name : undefined
  return typeof name === 'string' && SAFE_ERROR_NAMES.has(name) ? name : 'UnknownError'
}

async function publishPendingOutbox(env: Env): Promise<void> {
  const runtime = env as Env & { DB?: D1Database; WORKFLOW_QUEUE?: { send(message: WorkflowQueueMessage): Promise<void> } }
  if (!runtime.DB || !runtime.WORKFLOW_QUEUE) return
  const storage = new D1RunStorage(runtime.DB)
  await new OutboxPublisher(storage, async payload => {
    const message = payload as WorkflowQueueMessage
    if (!message || typeof message.runId !== 'string' || !message.runId) throw new Error('Invalid workflow queue payload')
    await runtime.WORKFLOW_QUEUE!.send(message)
  }, 10).publishBatch(10)
}
async function consumeWorkflowMessage(message: Message<WorkflowQueueMessage>, env: Env): Promise<void> {
  const runtime = env as unknown as { DB?: D1Database; ENVIRONMENT?: string }
  const body = message.body
  if (!body || typeof body.runId !== 'string' || !/^run_[A-Za-z0-9_-]{1,160}$/.test(body.runId)) { message.ack(); return }
  if (!runtime.DB && runtime.ENVIRONMENT === 'production') { message.retry(); return }
  const storage = resolveStorages(env).runStorage
  const now = new Date()
  const leaseToken = crypto.randomUUID()
  const claim = await storage.claimRun(body.runId, leaseToken, now.toISOString(), new Date(now.getTime() + 10 * 60_000).toISOString())
  if (!claim.ok) { message.ack(); return }
  const run = claim.run
  if (!run.workflowDefinitionSnapshot) {
    await storage.completeRun(run.id, leaseToken, 'failed', undefined, { code: 'WORKFLOW_SNAPSHOT_MISSING', message: 'Durable workflow definition snapshot is missing', retryable: false })
    message.ack()
    return
  }
  try {
    const result = await executeWorkflow(run.workflowDefinitionSnapshot, run)
    const completed = await storage.completeRun(run.id, leaseToken, result.status, result.output, result.error)
    if (completed) await storage.updateRun(run.id, { steps: result.steps, leaseToken })
    message.ack()
  } catch {
    const saved = await storage.completeRun(run.id, leaseToken, 'failed', undefined, { code: 'WORKFLOW_EXECUTION_INTERNAL_ERROR', message: 'Workflow execution failed unexpectedly', retryable: true })
    if (saved) message.ack(); else message.retry()
  }
}
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try { return await handleRequest(request, env) }
    catch (error) {
      console.error('api.unhandled_error', { errorName: safeErrorName(error) })
      return errorResponse('INTERNAL_ERROR', 'Internal server error', 500, true)
    }
  },
  async queue(batch: MessageBatch<unknown>, env: Env): Promise<void> {
    for (const rawMessage of batch.messages) {
      const message = rawMessage as Message<WorkflowQueueMessage>
      // Staging-only poison-message injection verifies real Cloudflare retry/DLQ wiring.
      const staging = env as Env & { E2E_QUEUE_FAILURE_TOKEN?: string }
      const body = message.body as unknown as { e2eFailureToken?: unknown } | null
      if (staging.ENVIRONMENT === 'staging' &&
          typeof staging.E2E_QUEUE_FAILURE_TOKEN === 'string' &&
          staging.E2E_QUEUE_FAILURE_TOKEN.length >= 32 &&
          body?.e2eFailureToken === staging.E2E_QUEUE_FAILURE_TOKEN) {
        message.retry()
        continue
      }
      try { await consumeWorkflowMessage(message, env) } catch { message.retry() }
    }
  },
  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(publishPendingOutbox(env))
  },
} satisfies ExportedHandler<Env>

/**
 * The legacy /workflows/test endpoints use module-level in-memory Maps and do not
 * invoke the Cloudflare Workflows binding. They are simulation-only and must fail
 * closed in production rather than reporting a false successful trigger.
 */
function isSimulatedWorkflowTestPath(path: string): boolean {
  return path === '/workflows/test' || path.startsWith('/workflows/test/')
}

function isWorkflowApiPath(path: string): boolean {
  return path === '/workflows' || path.startsWith('/workflows/') ||
    path === '/runs' || path.startsWith('/runs/')
}


/** Verify the account Worker's HS256 bearer token and resolve its subject against the users table. */
async function resolveAuthenticatedOwner(request: Request, env: Env): Promise<string | undefined> {
  const runtime = env as Env & { AUTH_SECRET?: string; DB?: D1Database; AUTH_DB?: D1Database; ENVIRONMENT?: string };
  const staging = runtime.ENVIRONMENT === 'staging';
  if (staging && typeof runtime.AUTH_SECRET === 'string') {
    const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(runtime.AUTH_SECRET)));
    console.info('Staging auth secret fingerprint', Array.from(digest).map(v => v.toString(16).padStart(2, '0')).join('').slice(0, 12));
  }
  const reject = (reason: string): undefined => {
    if (staging) console.warn('Staging auth rejected request', { reason });
    return undefined;
  };
  const secret = runtime.AUTH_SECRET;
  if (!runtime.DB || typeof secret !== 'string' || new TextEncoder().encode(secret).byteLength < 32 ||
      secret !== secret.trim() || new Set(Array.from(secret)).size < 8 ||
      /^(?:change.?me|replace.?me|your.?secret|example|password|secret)[s_-]*$/i.test(secret)) return reject('configuration');
  const match = /^Bearer\s+([^\s]+)$/i.exec(request.headers.get('authorization') ?? '');
  if (!match) return reject('missing-bearer');
  const parts = match[1].split('.');
  if (parts.length !== 3) return reject('malformed-token');
  try {
    const decode = (value: string) => {
      const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
      const binary = atob(base64 + '='.repeat((4 - base64.length % 4) % 4));
      return Uint8Array.from(binary, c => c.charCodeAt(0));
    };
    const header = JSON.parse(new TextDecoder().decode(decode(parts[0]))) as { alg?: string; typ?: string };
    if (header.alg !== 'HS256' || (header.typ !== undefined && header.typ !== 'JWT')) return reject('header');
    const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['verify']);
    const valid = await crypto.subtle.verify('HMAC', key, decode(parts[2]), new TextEncoder().encode(parts[0] + '.' + parts[1]));
    if (!valid) return reject('signature');
    const claims = JSON.parse(new TextDecoder().decode(decode(parts[1]))) as {
      sub?: unknown; exp?: unknown; nbf?: unknown; iat?: unknown;
    };
    const now = Date.now() / 1000;
    const clockSkewSeconds = 60;
    const maxTokenTtlSeconds = 30 * 24 * 60 * 60;
    if (typeof claims.sub !== 'string' || !claims.sub ||
        typeof claims.exp !== 'number' || !Number.isFinite(claims.exp) ||
        claims.exp <= now || claims.exp > now + maxTokenTtlSeconds + clockSkewSeconds) return reject('claims');
    if (claims.nbf !== undefined &&
        (typeof claims.nbf !== 'number' || !Number.isFinite(claims.nbf) ||
         claims.nbf > now + clockSkewSeconds || claims.nbf > claims.exp)) return reject('nbf');
    if (claims.iat !== undefined &&
        (typeof claims.iat !== 'number' || !Number.isFinite(claims.iat) ||
         claims.iat > now + clockSkewSeconds || claims.iat > claims.exp ||
         claims.exp - claims.iat > maxTokenTtlSeconds + clockSkewSeconds)) return reject('iat');
    const identityDb = runtime.AUTH_DB ?? runtime.DB;
    const user = await identityDb.prepare('SELECT id FROM users WHERE id = ?').bind(claims.sub).first<{ id: string }>();
    if (!user?.id) return reject(runtime.AUTH_DB ? 'identity-not-found-in-auth-db' : 'identity-not-found-in-db');
    return user.id;
  } catch (error) {
    if (staging) console.warn('Staging auth verification failed', { reason: error instanceof Error ? error.message.slice(0, 200) : 'unknown' });
    return undefined;
  }
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url)
    const path = url.pathname
    const method = request.method

    // Persistent workflow/run routes require a configured D1 binding and a verified
    // account identity before any owner-scoped storage operation. Production never
    // silently falls back to shared in-memory storage.
    const runtime = env as { DB?: D1Database; ENVIRONMENT?: string }
    let ownerId: string | undefined;
    if ((runtime.ENVIRONMENT === 'production' || Boolean(runtime.DB)) && isWorkflowApiPath(path)) {
      if (!runtime.DB || !(env as Env & { AUTH_SECRET?: string }).AUTH_SECRET) {
        return errorResponse('WORKFLOW_API_AUTH_NOT_CONFIGURED', 'Authentication is not configured for the persistent workflow API.', 503, false);
      }
      // The old test endpoint only mutates process-local Maps; it neither starts a
      // durable Cloudflare Workflow nor persists status/idempotency in D1. Do not
      // return a fake 202/200 response in production even after auth is configured.
      if (runtime.ENVIRONMENT === 'production' && isSimulatedWorkflowTestPath(path)) {
        return errorResponse(
          'WORKFLOW_TRIGGER_NOT_IMPLEMENTED',
          'The legacy simulated workflow trigger is disabled in production until durable execution is implemented.',
          503,
          false
        );
      }
      ownerId = await resolveAuthenticatedOwner(request, env);
      if (!ownerId) return errorResponse('UNAUTHORIZED', 'A valid bearer token for an existing account is required.', 401, false);
    }
    // Выбор хранилищ на каждый запрос по env (без глобального кэширования выбора)
    const storages = resolveStorages(env)

    // Health check endpoint
    if (path === '/health' && method === 'GET') {
      const health: HealthResponse = {
        status: 'ok',
        service: 'ai-automation-hub-backend',
        version: '1.0.0-prototype',
      }
      return Response.json(health)
    }

    // Workflows collection: GET /workflows, POST /workflows
    if (path === '/workflows') {
      return handleWorkflowsCollection(request, storages, ownerId)
    }

    // Создание запуска: POST /workflows/:id/runs
    const runsMatch = path.match(/^\/workflows\/([^/]+)\/runs$/)
    if (runsMatch && method === 'POST') {
      return handleCreateRun(request, storages, runsMatch[1], ownerId, (env as Env & { WORKFLOW_QUEUE?: { send(message: WorkflowQueueMessage): Promise<void> } }).WORKFLOW_QUEUE)
    }

    // Trigger test workflow endpoint (simulated) — проверяется ДО /workflows/:id,
    // иначе "/workflows/test" попадет под регулярное выражение ID
    if (path === '/workflows/test' && method === 'POST') {
      if (!isJsonContentType(request)) {
        return errorResponse('INVALID_CONTENT_TYPE', 'Content-Type must be application/json', 400, false)
      }
      const bodyResult = await readJsonBody(request)
      if ('error' in bodyResult) return bodyResult.error
      if (!bodyResult.data || typeof bodyResult.data !== 'object' || Array.isArray(bodyResult.data)) {
        return errorResponse('INVALID_REQUEST_BODY', 'Request body must be a JSON object', 400, false)
      }
      const body = bodyResult.data as WorkflowRequest

      try {
        // Idempotency check
        const idempotencyKey = body.idempotencyKey ? `${ownerId ?? ''}:${body.idempotencyKey}` : undefined
        if (idempotencyKey) {
          const existing = idempotencyStore.get(idempotencyKey)
          if (existing) {
            const response: WorkflowResponse = {
              workflowId: existing.workflowId,
              status: existing.status,
              message: 'Workflow already triggered (idempotent)',
            }
            return Response.json(response, { status: 200 })
          }
        }

        // Generate workflow ID
        const workflowId = `wf_${Date.now()}_${Math.random()
          .toString(36)
          .substring(2, 10)}`

        // Record idempotency
        if (idempotencyKey) {
          idempotencyStore.set(idempotencyKey, {
            workflowId,
            status: 'triggered',
          })
        }

        // Trigger the Workflow via Cloudflare Workflows API
        // In production: env.TEST_WORKFLOW.create(payload)
        // Local dev: simulate the trigger
        const payload = {
          input: body.input,
          idempotencyKey: body.idempotencyKey,
          triggerSource: 'api',
        }

        // Store initial execution state
        workflowExecutions.set(`${ownerId ?? ''}:${workflowId}`, {
          id: workflowId,
          input: body.input,
          status: 'triggered',
          results: [],
          createdAt: new Date().toISOString(),
          updatedAt: new Date().toISOString(),
        })

        const response: WorkflowResponse = {
          workflowId,
          status: 'triggered',
          message: 'Workflow triggered successfully',
        }

        return Response.json(response, { status: 202 })
      } catch {
        // Never reflect parser/runtime exception messages to clients.
        return errorResponse('INVALID_REQUEST', 'Request could not be processed', 400, false)
      }
    }

    // Workflow by ID: GET /workflows/:id, PUT /workflows/:id
    const workflowIdMatch = path.match(/^\/workflows\/([^/]+)$/)
    if (workflowIdMatch) {
      return handleWorkflowById(request, storages, workflowIdMatch[1], ownerId)
    }

    // Get run state: GET /runs/:id
    const runMatch = path.match(/^\/runs\/([^/]+)$/)
    if (runMatch && method === 'GET') {
      return handleGetRun(request, storages, runMatch[1], ownerId)
    }

    // Get run steps: GET /runs/:id/steps
    const stepsMatch = path.match(/^\/runs\/([^/]+)\/steps$/)
    if (stepsMatch && method === 'GET') {
      return handleGetRunSteps(request, storages, stepsMatch[1], ownerId)
    }

    // Get workflow status (test endpoint)
    if (path.startsWith('/workflows/test/') && method === 'GET') {
      const workflowId = path.split('/').pop()
      if (!workflowId) {
        return Response.json({ error: 'Workflow ID required' }, { status: 400 })
      }

      const execution = workflowExecutions.get(`${ownerId ?? ''}:${workflowId}`)
      if (!execution) {
        return Response.json({ error: 'Workflow not found' }, { status: 404 })
      }

      return Response.json(execution, { status: 200 })
    }

    return Response.json({ error: 'Not found' }, { status: 404 })
}

// Export the Workflow class for wrangler to detect
export { TestWorkflow }
