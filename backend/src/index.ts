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
import {
  errorResponse,
  successResponse,
  readJsonBody,
  isJsonContentType,
} from './workflow/api-types.js'
import {
  AccountError,
  D1AccountStorage,
  InMemoryAccountStorage,
  extractBearer,
  loginUser,
  registerUser,
  requireSession,
  type AccountStorage,
  type SyncRecord,
} from './workflow/accounts.js'
import {
  handleBrowserSessionItem,
  handleBrowserSessionsCollection,
  FetchBrowserRunnerClient,
  D1BrowserSessionStorage,
  type BrowserSessionStorage,
} from './workflow/browser.js'
import { InMemoryBrowserSessionStorage } from './workflow/browser.js'

// In-memory idempotency store (local dev only; production uses D1/KV)
const idempotencyStore = new Map<string, { workflowId: string; status: string }>()
const idempotencyStoreSet = (key: string, value: { workflowId: string; status: string }) =>
  idempotencyStore.set(key, value)

// In-memory workflow executions (local dev only; production uses D1)
const workflowExecutions = new Map<string, any>()
const workflowExecutionsSet = (key: string, value: any) => workflowExecutions.set(key, value)

// Зависимости запроса: реализации хранилищ workflow и запусков.
export interface Storages {
  workflowStorage: WorkflowStorage
  runStorage: RunStorage
  /** Аккаунты, сессии и синхронизируемые сценарии (P0.3). */
  accountStorage: AccountStorage
  /** Сессии удалённого браузера (P1). */
  browserSessionStorage: BrowserSessionStorage
}

// Единое in-memory состояние для локального/тестового режима (env без DB).
// Создаётся один раз на модуль, чтобы запросы с env={} видели общие данные.
// ОГРАНИЧЕНИЕ: данные теряются при перезапуске Worker.
const memoryStorages: Storages = {
  workflowStorage: new InMemoryWorkflowStorage(),
  runStorage: new InMemoryRunStorage(),
  accountStorage: new InMemoryAccountStorage(),
  browserSessionStorage: new InMemoryBrowserSessionStorage(),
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
      accountStorage: new D1AccountStorage(db),
      browserSessionStorage: new D1BrowserSessionStorage(db),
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
  storages: Storages
): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const list = await storages.workflowStorage.list()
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

    const definition = await storages.workflowStorage.create(bodyResult.data as CreateWorkflowRequest)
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
  id: string
): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const definition = await storages.workflowStorage.getById(id)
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

    const existing = await storages.workflowStorage.getById(id)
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
      })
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
  workflowId: string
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
  const existing = await storages.workflowStorage.getById(workflowId)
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

  let run: WorkflowRun
  if (idempotencyKey) {
    // Атомарное резервирование ключа + создание run (или чтение существующей записи)
    const attempt = await storages.runStorage.createRunWithIdempotencyKey(idempotencyKey, requestHash, {
      workflowId: existing.id,
      workflowVersion: existing.version,
      workflowDefinitionSnapshot: existing,
      input: bodyData.input,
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
      const existingRun = await storages.runStorage.getById(record.runId)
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
    })
  }

  // Переводим run в статус 'running' перед началом исполнения.
  const runningAt = new Date().toISOString()
  try {
    await storages.runStorage.updateRun(run.id, {
      status: 'running',
      startedAt: runningAt,
    })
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
      })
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
    })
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
      })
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
  runId: string
): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await storages.runStorage.getById(runId)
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
  runId: string
): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await storages.runStorage.getById(runId)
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

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      return await handleRequest(request, env)
    } catch (error) {
      // Логируем только фиксированное событие и безопасное имя класса ошибки.
      // Не передаём объект исключения, message, stack, SQL или данные запроса.
      // Клиенту — только безопасный контракт 500 без внутренних деталей.
      console.error('api.unhandled_error', { errorName: safeErrorName(error) })
      return errorResponse('INTERNAL_ERROR', 'Internal server error', 500, true)
    }
  },
} satisfies ExportedHandler<Env>

// --- API-аутентификация (Stage №80) ---
// Bearer-токен из секрета Worker API_TOKEN. Сравнение — по SHA-256 дайджестам,
// constant-time (XOR-аккумулятор), чтобы не было timing-утечки и небезопасных
// преобразований токена. Секрет никогда не логируется и не попадает в ответы.

/** true, если запрошенный маршрут публичный (не требует auth). */
function isPublicRoute(path: string, method: string): boolean {
  return path === '/health' && method === 'GET'
}

/**
 * Маршруты аккаунтов и синхронизации используют СОБСТВЕННУЮ авторизацию
 * (сессионный токен пользователя), а не сервисный API_TOKEN: клиент
 * хранит токен сессии, выданный при входе. Поэтому они исключены из
 * централизованной проверки API_TOKEN и защищаются внутри обработчиков.
 */
function isAccountRoute(path: string, method: string): boolean {
  if (method === 'POST' && (path === '/auth/register' || path === '/auth/login' || path === '/auth/logout')) return true
  if (method === 'GET' && (path === '/auth/me' || path === '/sync/pull')) return true
  if (method === 'POST' && path === '/sync/push') return true
  return false
}

/** Constant-time сравнение двух строк через SHA-256 дайджесты. */
async function safeTokenEquals(a: string, b: string): Promise<boolean> {
  try {
    const enc = new TextEncoder()
    const ha = new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(a)))
    const hb = new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(b)))
    let diff = 0
    for (let i = 0; i < ha.length; i++) diff |= ha[i] ^ hb[i]
    return diff === 0
  } catch {
    // Web Crypto / не-строковые значения — fail-safe: не совпадает.
    return false
  }
}

/**
 * Политика доступа:
 * - GET /health — публичный (не раскрывает внутренние детали окружения).
 * - Все остальные маршруты требуют `Authorization: Bearer <API_TOKEN>`.
 * - Если API_TOKEN задан — токен обязан совпасть (иначе 401).
 * - Если API_TOKEN НЕ задан — fail-closed (401), КРОМЕ явно документированного
 *   local-dev режима: ENVIRONMENT === 'development' (или не задан — дефолт тестов)
 *   и секрет отсутствует. В production (ENVIRONMENT != 'development') без секрета
 *   все защищённые маршруты закрыты — никакого молчаливого open-режима.
 */
async function checkApiAuth(request: Request, env: Env): Promise<Response | null> {
  const url = new URL(request.url)
  if (isPublicRoute(url.pathname, request.method)) return null
  // Аккаунтные маршруты имеют собственную сессионную авторизацию.
  if (isAccountRoute(url.pathname, request.method)) return null

  const configured = env.API_TOKEN
  const devMode = (env.ENVIRONMENT ?? 'development') === 'development'
  if (!configured) {
    if (devMode) return null // документированный local-dev режим без секрета
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401)
  }

  const header = request.headers.get('authorization') ?? ''
  const match = header.match(/^Bearer\s+(.+)$/i)
  if (!match) {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401)
  }
  const provided = match[1].trim()
  if (provided === '') {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401)
  }
  if (!(await safeTokenEquals(provided, configured))) {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401)
  }
  return null
}

// --- Аккаунты и синхронизация (P0.3) ---

/** Единый маппинг ошибок аккаунтного слоя в API-ответ. */
function accountErrorResponse(e: unknown): Response {
  if (e instanceof AccountError) {
    return errorResponse(e.code, e.message, e.status, false)
  }
  return errorResponse('INTERNAL_ERROR', 'Внутренняя ошибка', 500, true)
}

/** Разбор JSON-тела с проверкой content-type и лимита размера. */
async function readJsonStrict(request: Request): Promise<unknown | Response> {
  if (!isJsonContentType(request)) {
    return errorResponse('INVALID_CONTENT_TYPE', 'Content-Type must be application/json', 415, false)
  }
  const parsed = await readJsonBody(request)
  if ('error' in parsed) return parsed.error
  return parsed.data
}

async function handleAuthRegister(request: Request, storages: Storages): Promise<Response> {
  try {
    const body = (await readJsonStrict(request)) as { email?: string; password?: string } | Response
    if (body instanceof Response) return body
    const user = await registerUser(
      storages.accountStorage,
      String(body?.email ?? ''),
      String(body?.password ?? '')
    )
    return successResponse({ user }, 201)
  } catch (e) {
    return accountErrorResponse(e)
  }
}

async function handleAuthLogin(request: Request, storages: Storages): Promise<Response> {
  try {
    const body = (await readJsonStrict(request)) as { email?: string; password?: string } | Response
    if (body instanceof Response) return body
    const session = await loginUser(
      storages.accountStorage,
      String(body?.email ?? ''),
      String(body?.password ?? '')
    )
    return successResponse({
      token: session.token,
      expiresAt: session.expiresAt,
      user: session.user,
    })
  } catch (e) {
    return accountErrorResponse(e)
  }
}

async function handleAuthMe(request: Request, storages: Storages): Promise<Response> {
  try {
    const token = extractBearer(request.headers.get('authorization'))
    const user = await requireSession(storages.accountStorage, token)
    return successResponse({ user })
  } catch (e) {
    return accountErrorResponse(e)
  }
}

async function handleAuthLogout(request: Request, storages: Storages): Promise<Response> {
  try {
    const token = extractBearer(request.headers.get('authorization'))
    await requireSession(storages.accountStorage, token)
    if (token) await storages.accountStorage.deleteSession(token)
    return successResponse({ ok: true })
  } catch (e) {
    return accountErrorResponse(e)
  }
}

/** Валидация одной входящей записи синхронизации. */
function parseSyncRecord(raw: unknown): SyncRecord {
  const r = raw as Record<string, unknown>
  const recordDeleted = r?.deleted === true || r?.deleted === 1
  const scenarioId = String(r?.scenarioId ?? '').trim()
  if (!scenarioId) throw new AccountError('VALIDATION_ERROR', 'scenarioId обязателен', 400)
  const payload = String(r?.payload ?? '')
  if (!recordDeleted && (!payload || payload.length > 256 * 1024)) {
    throw new AccountError('VALIDATION_ERROR', 'payload отсутствует или слишком велик', 400)
  }
  const updatedAt = String(r?.updatedAt ?? '')
  if (!updatedAt || Number.isNaN(new Date(updatedAt).getTime())) {
    throw new AccountError('VALIDATION_ERROR', 'updatedAt должен быть корректной ISO-датой', 400)
  }
  const versionRaw = Number(r?.version ?? 1)
  const version = Number.isFinite(versionRaw) && versionRaw > 0 ? Math.floor(versionRaw) : 1
  return {
    scenarioId,
    name: String(r?.name ?? scenarioId).slice(0, 200),
    payload,
    version,
    updatedAt: new Date(updatedAt).toISOString(),
    deleted: r?.deleted === true || r?.deleted === 1,
  }
}

async function handleSyncPush(request: Request, storages: Storages): Promise<Response> {
  try {
    const token = extractBearer(request.headers.get('authorization'))
    const user = await requireSession(storages.accountStorage, token)
    const body = (await readJsonStrict(request)) as { records?: unknown[] } | Response
    if (body instanceof Response) return body
    const rawRecords = Array.isArray(body?.records) ? body.records : []
    if (rawRecords.length > 500) {
      throw new AccountError('VALIDATION_ERROR', 'Не более 500 записей за один push', 400)
    }
    const accepted: string[] = []
    const rejected: string[] = []
    for (const raw of rawRecords) {
      const record = parseSyncRecord(raw)
      const ok = await storages.accountStorage.upsertSyncRecord(user.id, record)
      if (ok) accepted.push(record.scenarioId)
      else rejected.push(record.scenarioId)
    }
    return successResponse({ accepted, rejected, serverTime: new Date().toISOString() })
  } catch (e) {
    return accountErrorResponse(e)
  }
}

async function handleSyncPull(request: Request, storages: Storages): Promise<Response> {
  try {
    const token = extractBearer(request.headers.get('authorization'))
    const user = await requireSession(storages.accountStorage, token)
    const records = await storages.accountStorage.listSyncRecords(user.id)
    return successResponse({ records, serverTime: new Date().toISOString() })
  } catch (e) {
    return accountErrorResponse(e)
  }
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url)
    const path = url.pathname
    const method = request.method

    // Центральная проверка auth ДО маршрутизации: обход через альтернативные
    // пути (/workflows/test/runs и т.п.) невозможен.
    const authError = await checkApiAuth(request, env)
    if (authError) return authError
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

    // --- Аккаунты и синхронизация (P0.3) ---
    if (path === '/auth/register' && method === 'POST') {
      return handleAuthRegister(request, storages)
    }
    if (path === '/auth/login' && method === 'POST') {
      return handleAuthLogin(request, storages)
    }
    if (path === '/auth/me' && method === 'GET') {
      return handleAuthMe(request, storages)
    }
    if (path === '/auth/logout' && method === 'POST') {
      return handleAuthLogout(request, storages)
    }
    if (path === '/sync/push' && method === 'POST') {
      return handleSyncPush(request, storages)
    }
    if (path === '/sync/pull' && method === 'GET') {
      return handleSyncPull(request, storages)
    }

    // --- Удалённый браузер (P1) ---
    if (path === '/browser/sessions' && (method === 'POST' || method === 'GET')) {
      if (method === 'POST' && (
        !env.BROWSER_RUNNER_URL ||
        !env.BROWSER_RUNNER_TOKEN ||
        env.BROWSER_RUNNER_TOKEN.length < 32
      )) {
        return errorResponse('RUNNER_NOT_CONFIGURED', 'Browser runner HTTPS URL and strong token must be configured on the server', 503, false)
      }
      return handleBrowserSessionsCollection(request, {
        accountStorage: storages.accountStorage,
        sessionStorage: storages.browserSessionStorage,
        runnerClient: new FetchBrowserRunnerClient(env.BROWSER_RUNNER_TOKEN),
        configuredRunnerUrl: env.BROWSER_RUNNER_URL,
        requireConfiguredRunner: true,
      })
    }
    const browserSessionMatch = path.match(/^\/browser\/sessions\/([^/]+)(?:\/(?:open|eval))?$/)
    if (browserSessionMatch && (method === 'POST' || method === 'DELETE')) {
      return handleBrowserSessionItem(request, browserSessionMatch[1], {
        accountStorage: storages.accountStorage,
        sessionStorage: storages.browserSessionStorage,
        runnerClient: new FetchBrowserRunnerClient(env.BROWSER_RUNNER_TOKEN),
      })
    }

    // Workflows collection: GET /workflows, POST /workflows
    if (path === '/workflows') {
      return handleWorkflowsCollection(request, storages)
    }

    // Создание запуска: POST /workflows/:id/runs
    const runsMatch = path.match(/^\/workflows\/([^/]+)\/runs$/)
    if (runsMatch && method === 'POST') {
      return handleCreateRun(request, storages, runsMatch[1])
    }

    // Trigger test workflow endpoint (simulated) — проверяется ДО /workflows/:id,
    // иначе "/workflows/test" попадет под регулярное выражение ID
    if (path === '/workflows/test' && method === 'POST') {
      try {
        const body: WorkflowRequest = (await request.json()) as WorkflowRequest

        // Idempotency check
        const idempotencyKey = body.idempotencyKey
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
          idempotencyStoreSet(idempotencyKey, {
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
        workflowExecutionsSet(workflowId, {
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
      } catch (error: any) {
        return Response.json(
          { error: 'Invalid request', detail: error?.message ?? String(error) },
          { status: 400 }
        )
      }
    }

    // Workflow by ID: GET /workflows/:id, PUT /workflows/:id
    const workflowIdMatch = path.match(/^\/workflows\/([^/]+)$/)
    if (workflowIdMatch) {
      return handleWorkflowById(request, storages, workflowIdMatch[1])
    }

    // Get run state: GET /runs/:id
    const runMatch = path.match(/^\/runs\/([^/]+)$/)
    if (runMatch && method === 'GET') {
      return handleGetRun(request, storages, runMatch[1])
    }

    // Get run steps: GET /runs/:id/steps
    const stepsMatch = path.match(/^\/runs\/([^/]+)\/steps$/)
    if (stepsMatch && method === 'GET') {
      return handleGetRunSteps(request, storages, stepsMatch[1])
    }

    // Get workflow status (test endpoint)
    if (path.startsWith('/workflows/test/') && method === 'GET') {
      const workflowId = path.split('/').pop()
      if (!workflowId) {
        return Response.json({ error: 'Workflow ID required' }, { status: 400 })
      }

      const execution = workflowExecutions.get(workflowId)
      if (!execution) {
        return Response.json({ error: 'Workflow not found' }, { status: 404 })
      }

      return Response.json(execution, { status: 200 })
    }

    return Response.json({ error: 'Not found' }, { status: 404 })
}

// Export the Workflow class for wrangler to detect
export { TestWorkflow }
