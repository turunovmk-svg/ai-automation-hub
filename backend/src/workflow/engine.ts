/**
 * Workflow Engine — минимальный детерминированный исполнитель workflow.
 *
 * Поддерживаемые типы узлов (безопасные, без внешней сети и без произвольного кода):
 *   - 'delay'       — пауза на указанное количество миллисекунд
 *   - 'set-variable'— сохраняет значение в контекст выполнения
 *   - 'condition'   — ветвление по условию (true/false). Условные узлы требуют
 *     поля branch на исходящих соединениях: 'true' или 'false'.
 *
 * Не поддерживаются (требуют внешней сети или произвольного кода):
 *   - 'http-request', 'ai-prompt', 'telegram-send', 'webhook'
 *
 * Ограничения:
 *   - Максимальный размер входных данных и результата: 64 KiB
 *   - Максимальное количество шагов: 1000
 *   - Максимальное время выполнения одного шага: 30 секунд
 */

import type {
  WorkflowDefinition,
  WorkflowNode,
  WorkflowConnection,
  WorkflowRun,
  WorkflowStepRun,
  ErrorInfo,
  StepRunStatus,
  WorkflowStatus,
} from './types'

const MAX_STEPS = 1000
const MAX_RESULT_SIZE = 64 * 1024
const MAX_STEP_TIME_MS = 30000

export interface EngineContext {
  [key: string]: unknown
}

/**
 * Результат выполнения одного шага.
 */
export interface StepExecutionResult {
  stepRun: WorkflowStepRun
  contextUpdate: EngineContext
  shouldStop: boolean
}

/**
 * Проверяет, что размер объекта не превышает лимит (в байтах, UTF-8).
 */
function checkSize(value: unknown, label: string): void {
  const size = new TextEncoder().encode(JSON.stringify(value)).byteLength
  if (size > MAX_RESULT_SIZE) {
    throw new Error(`${label} exceeds ${MAX_RESULT_SIZE} bytes limit`)
  }
}

/**
 * 深拷贝 JSON 兼容的值（对象、数组、原始值）。
 * 用于在步骤之间隔离上下文，防止嵌套对象被意外共享修改。
 */
function deepClone(value: unknown): unknown {
  if (value === null || typeof value !== 'object') {
    return value
  }
  if (Array.isArray(value)) {
    return value.map(item => deepClone(item))
  }
  const cloned: Record<string, unknown> = {}
  for (const [key, val] of Object.entries(value)) {
    cloned[key] = deepClone(val)
  }
  return cloned
}

/**
 * 深度合并 source 到 target，用于把 step 的 contextUpdate 合并到主上下文中。
 * 对象递归合并，其他类型直接替换。
 */
function deepMerge(target: Record<string, unknown>, source: Record<string, unknown>): Record<string, unknown> {
  for (const [key, value] of Object.entries(source)) {
    if (
      value &&
      typeof value === 'object' &&
      !Array.isArray(value) &&
      target[key] &&
      typeof target[key] === 'object' &&
      !Array.isArray(target[key])
    ) {
      deepMerge(target[key] as Record<string, unknown>, value as Record<string, unknown>)
    } else {
      target[key] = deepClone(value)
    }
  }
  return target
}

/**
 * Создаёт объект ошибки шага.
 */

/**
 * Parse a comparison literal without coercing workflow values to strings.
 * Quoted values remain strings; JSON primitive literals retain their types.
 * Other unquoted tokens preserve the legacy string-comparison behavior.
 */
function parseConditionLiteral(rawValue: string): unknown {
  const value = rawValue.trim()
  if (value.length >= 2 && value[0] === "'" && value[value.length - 1] === "'") {
    return value.slice(1, -1)
  }
  if (value.length >= 2 && value[0] === '"' && value[value.length - 1] === '"') {
    try {
      const parsed: unknown = JSON.parse(value)
      if (typeof parsed === 'string') return parsed
    } catch {
      // Preserve legacy quoted-string behavior for malformed escape sequences.
    }
    return value.slice(1, -1)
  }
  if (value === 'true' || value === 'false' || value === 'null') {
    return JSON.parse(value) as boolean | null
  }
  if (/^-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?$/.test(value)) {
    const numeric = Number(value)
    if (Number.isFinite(numeric)) return numeric
  }
  return value
}

function makeStepError(code: string, message: string, retryable = false): ErrorInfo {
  return { code, message, retryable }
}

/**
 * Выполняет один узел workflow.
 */
async function executeNode(
  node: WorkflowNode,
  context: EngineContext,
  attempt: number
): Promise<{ output: unknown; contextUpdate: EngineContext }> {
  const startTime = Date.now()

  switch (node.type) {
    case 'delay': {
      const ms = typeof node.config.delayMs === 'number' ? node.config.delayMs : 0
      if (ms < 0 || ms > MAX_STEP_TIME_MS) {
        throw makeStepError('INVALID_CONFIG', 'delayMs must be between 0 and 30000', false)
      }
      await new Promise((resolve) => setTimeout(resolve, ms))
      return { output: { delayedMs: ms }, contextUpdate: {} }
    }

    case 'set-variable': {
      const key = typeof node.config['key'] === 'string' ? node.config['key'] : ''
      if (!key) {
        throw makeStepError('INVALID_CONFIG', 'key is required', false)
      }
      const value = node.config['value']
      checkSize(value, `variable '${key}' value`)
      return {
        output: { [key]: value },
        contextUpdate: { [key]: value },
      }
    }

    case 'condition': {
      const condition = typeof node.config.condition === 'string' ? node.config.condition : ''
      // Поддерживаем только простые проверки: 'variable === value' или 'variable !== value'
      let result = false
      const match = condition.match(/^(\w+)\s*===\s*(.+)$/)
      if (match) {
        const varName = match[1]
        const expected = parseConditionLiteral(match[2])
        result = context[varName] === expected
      } else {
        const match2 = condition.match(/^(\w+)\s*!==\s*(.+)$/)
        if (match2) {
          const varName = match2[1]
          const expected = parseConditionLiteral(match2[2])
          result = context[varName] !== expected
        }
      }
      return { output: { result }, contextUpdate: {} }
    }

    default:
      throw makeStepError('UNSUPPORTED_NODE_TYPE', `Node type "${node.type}" is not supported by the engine`, false)
  }
}

/**
 * Выполняет весь workflow_graph для заданного запуска.
 * Возвращает обновлённый WorkflowRun с результатами всех шагов.
 */
export async function executeWorkflow(
  definition: WorkflowDefinition,
  run: WorkflowRun
): Promise<WorkflowRun> {
  const nodesById = new Map<string, WorkflowNode>()
  for (const node of definition.nodes) {
    nodesById.set(node.id, node)
  }

  // Построим adjacency list: sourceNodeId -> [targetNodeId]
  const outgoing = new Map<string, WorkflowConnection[]>()
  for (const node of definition.nodes) {
    outgoing.set(node.id, [])
  }
  for (const conn of definition.connections) {
    const targets = outgoing.get(conn.sourceNodeId)
    if (targets) {
      targets.push(conn)
    }
  }

  const context: EngineContext = run.input && typeof run.input === 'object' && !Array.isArray(run.input) ? { ...run.input } : {}
  const stepRuns: WorkflowStepRun[] = []
  let stepCounter = 0

  // inDegree: неразрешённые входящие соединения
  // hasActiveInput: пришёл ли хотя бы один активный вход (выполненный предшественник)
  const inDegree = new Map<string, number>()
  const hasActiveInput = new Map<string, boolean>()
  for (const node of definition.nodes) {
    inDegree.set(node.id, 0)
    hasActiveInput.set(node.id, false)
  }
  for (const conn of definition.connections) {
    inDegree.set(conn.targetNodeId, (inDegree.get(conn.targetNodeId) ?? 0) + 1)
  }

  // Kahn's algorithm с очередями выполнения и пропуска
  const executeQueue: string[] = []
  const skipQueue: string[] = []
  for (const [nodeId, degree] of inDegree) {
    if (degree === 0) {
      executeQueue.push(nodeId)
    }
  }

  let runStatus: WorkflowStatus = 'completed'
  let runError: ErrorInfo | undefined
  let runOutput: unknown = undefined

  while (executeQueue.length > 0 || skipQueue.length > 0) {
    if (stepRuns.length >= MAX_STEPS) {
      runStatus = 'failed'
      runError = makeStepError('TOO_MANY_STEPS', `Maximum ${MAX_STEPS} steps exceeded`, false)
      break
    }

    let nodeId: string
    let isSkipped = false
    if (executeQueue.length > 0) {
      nodeId = executeQueue.shift()!
    } else {
      nodeId = skipQueue.shift()!
      isSkipped = true
    }

    const node = nodesById.get(nodeId)
    if (!node) {
      continue
    }

    // Если узел пропущен (все зависимости разрешены, но ни один не активен),
    // распространяем пропуск по исходящим соединениям.
    if (isSkipped) {
      const targets = outgoing.get(nodeId)
      if (targets) {
        for (const connection of targets) {
          const target = connection.targetNodeId
          const newDegree = (inDegree.get(target) ?? 0) - 1
          inDegree.set(target, newDegree)
          if (newDegree === 0) {
            if (hasActiveInput.get(target)) {
              executeQueue.push(target)
            } else {
              skipQueue.push(target)
            }
          }
        }
      }
      continue
    }

    const stepId = `step_${Date.now()}_${stepCounter++}`
    const startedAt = new Date().toISOString()

    const stepRun: WorkflowStepRun = {
      id: stepId,
      runId: run.id,
      nodeId: node.id,
      status: 'running',
      attempt: 1,
      input: deepClone(context), // Snapshot of context at step execution time (deep copy to prevent shared references)
      startedAt,
    }

    let stepOutput: unknown = undefined
    let stepError: ErrorInfo | undefined
    let stepStatus: StepRunStatus = 'completed'
    let contextUpdate: EngineContext = {}

    try {
      checkSize(context, 'input context')
      const result = await executeNode(node, context, 1)
      stepOutput = result.output
      contextUpdate = result.contextUpdate
      checkSize(result.output, `output of node '${node.id}'`)
      deepMerge(context, contextUpdate)
    } catch (err: any) {
      stepStatus = 'failed'
      stepError = {
        code: err.code || 'STEP_ERROR',
        message: err.message || String(err),
        retryable: false,
      }
      runStatus = 'failed'
      runError = stepError
      // Останавливаем выполнение при ошибке
      stepRun.status = stepStatus
      stepRun.output = stepOutput
      stepRun.error = stepError
      stepRun.finishedAt = new Date().toISOString()
      stepRuns.push(stepRun)
      break
    }

    stepRun.status = stepStatus
    stepRun.output = deepClone(stepOutput)
    stepRun.finishedAt = new Date().toISOString()
    stepRuns.push(stepRun)

    // Распространяем результат по исходящим соединениям.
    // Для узла condition выбираем только ветку с подходящим branch.
    const targets = outgoing.get(node.id)
    if (targets) {
      for (const conn of targets) {
        const target = conn.targetNodeId
        let shouldFollow = true
        if (node.type === 'condition') {
          const conditionResult = stepOutput && typeof stepOutput === 'object' && (stepOutput as { result?: boolean }).result === true
          shouldFollow = conditionResult ? conn.branch === 'true' : conn.branch === 'false'
        }

        const newDegree = (inDegree.get(target) ?? 0) - 1
        inDegree.set(target, newDegree)
        if (shouldFollow) {
          hasActiveInput.set(target, true)
        }
        if (newDegree === 0) {
          if (hasActiveInput.get(target)) {
            executeQueue.push(target)
          } else {
            skipQueue.push(target)
          }
        }
      }
    }
  }

  const finishedAt = new Date().toISOString()

  if (runStatus === 'completed') {
    runOutput = deepClone(context)
  }

  return {
    id: run.id,
    workflowId: run.workflowId,
    workflowVersion: run.workflowVersion,
    workflowDefinitionSnapshot: run.workflowDefinitionSnapshot
      ? JSON.parse(JSON.stringify(run.workflowDefinitionSnapshot))
      : undefined,
    status: runStatus,
    input: run.input,
    output: runOutput,
    error: runError,
    createdAt: run.createdAt,
    startedAt: stepRuns.length > 0 ? stepRuns[0].startedAt : run.startedAt,
    finishedAt,
    steps: stepRuns,
  }
}

export { executeNode }
export { MAX_STEPS, MAX_RESULT_SIZE, MAX_STEP_TIME_MS }