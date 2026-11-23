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

  // Создаём запуск со статусом 'queued' и снимком определения
  const run = await storages.runStorage.create({
    workflowId: existing.id,
    workflowVersion: existing.version,
    workflowDefinitionSnapshot: existing,
    input: bodyData.input,
  })

  // Выполняем workflow синхронно (в текущей среде нет фонового исполнителя)
  const executedRun = await executeWorkflow(existing, run)

  // Сохраняем обновлённый запуск
  const updatedRun = await storages.runStorage.updateRun(executedRun.id, {
    status: executedRun.status,
    output: executedRun.output,
    error: executedRun.error,
    startedAt: executedRun.startedAt,
    finishedAt: executedRun.finishedAt,
    steps: executedRun.steps,
  })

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

async function handleRequest(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url)
    const path = url.pathname
    const method = request.method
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
        workflowExecutions.set(workflowId, {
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
