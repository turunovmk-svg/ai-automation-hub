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
} from './workflow/types'
import { InMemoryWorkflowStorage } from './workflow/storage.js'
import {
  validateCreateWorkflowRequest,
  type ValidationError,
} from './workflow/validation.js'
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
    const list: WorkflowListItem[] = workflowStorage.list()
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

    const definition = workflowStorage.create(bodyResult.data as CreateWorkflowRequest)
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
    const definition = workflowStorage.getById(id)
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

    const existing = workflowStorage.getById(id)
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

    const updated = workflowStorage.update(id, {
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

    // Workflow by ID: GET /workflows/:id, PUT /workflows/:id
    const workflowIdMatch = path.match(/^\/workflows\/([^/]+)$/)
    if (workflowIdMatch) {
      return handleWorkflowById(request, workflowIdMatch[1])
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
