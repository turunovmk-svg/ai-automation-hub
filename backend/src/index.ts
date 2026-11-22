import type {
  HealthResponse,
  WorkflowRequest,
  WorkflowResponse,
} from './types'
import type { Env } from './env'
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
  RunStorage,
  InMemoryRunStorage,
} from './workflow/storage.js'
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

// In-memory storage for workflow definitions (local dev only; production uses D1)
// ОГРАНИЧЕНИЕ: данные теряются при перезапуске Worker.
const workflowStorage = new InMemoryWorkflowStorage()

// In-memory storage for workflow runs (local dev only; production uses D1)
// ОГРАНИЧЕНИЕ: данные теряются при перезапуске Worker.
const runStorage: RunStorage = new InMemoryRunStorage()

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
async function handleWorkflowsCollection(request: Request): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const list = await workflowStorage.list()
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

    const definition = await workflowStorage.create(bodyResult.data as CreateWorkflowRequest)
    return successResponse(definition, 201)
  }

  return methodNotAllowed(['GET', 'POST'])
}

/**
 * Обрабатывает запросы к /workflows/:id (получение и обновление).
 */
async function handleWorkflowById(
  request: Request,
  id: string
): Promise<Response> {
  const method = request.method

  if (method === 'GET') {
    const definition = await workflowStorage.getById(id)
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

    const existing = await workflowStorage.getById(id)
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

    const updated = await workflowStorage.update(id, {
      name: merged.name,
      nodes: merged.nodes,
      connections: merged.connections,
    })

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
  const existing = await workflowStorage.getById(workflowId)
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
  const run = await runStorage.create({
    workflowId: existing.id,
    workflowVersion: existing.version,
    workflowDefinitionSnapshot: existing,
    input: bodyData.input,
  })

  // Выполняем workflow синхронно (в текущей среде нет фонового исполнителя)
  const executedRun = await executeWorkflow(existing, run)

    const run = await runStorage.create({
  const updatedRun = await runStorage.updateRun(executedRun.id, {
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
async function handleGetRun(request: Request, runId: string): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await runStorage.getById(runId)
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
  runId: string
): Promise<Response> {
  const method = request.method

  if (method !== 'GET') {
    return methodNotAllowed(['GET'])
  }

  const run = await runStorage.getById(runId)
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

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url)
    const path = url.pathname
    const method = request.method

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
      return handleWorkflowsCollection(request)
    }

    // Создание запуска: POST /workflows/:id/runs
    const runsMatch = path.match(/^\/workflows\/([^/]+)\/runs$/)
    if (runsMatch && method === 'POST') {
      return handleCreateRun(request, runsMatch[1])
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
      return handleWorkflowById(request, workflowIdMatch[1])
    }

    // Get run state: GET /runs/:id
    const runMatch = path.match(/^\/runs\/([^/]+)$/)
    if (runMatch && method === 'GET') {
      return handleGetRun(request, runMatch[1])
    }

    // Get run steps: GET /runs/:id/steps
    const stepsMatch = path.match(/^\/runs\/([^/]+)\/steps$/)
    if (stepsMatch && method === 'GET') {
      return handleGetRunSteps(request, stepsMatch[1])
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
  },
} satisfies ExportedHandler<Env>

// Export the Workflow class for wrangler to detect
export { TestWorkflow }
