/**
 * Workflow Engine — интерфейс хранилища определений workflow.
 * Реализация на этом этапе: in-memory Map.
 * Данные теряются при перезапуске Worker — это документированное ограничение.
 * Интерфейс отделяет логику хранения от HTTP-обработчиков,
 * чтобы позже заменить на D1 без переписывания endpoint.
 */

import type {
  WorkflowDefinition,
  CreateWorkflowRequest,
  UpdateWorkflowRequest,
  WorkflowListItem,
  WorkflowRun,
} from './types'

/**
 * Сигнализирует о конфликте версий при обновлении workflow (optimistic concurrency).
 * D1-реализация бросает его, когда запись изменилась между чтением и записью.
 * InMemory-реализация не бросает (однопоточная Map).
 */
export class WorkflowConflictError extends Error {
  constructor(
    public readonly workflowId: string,
    public readonly expectedVersion: number,
    public readonly actualVersion: number
  ) {
    super(
      `Workflow "${workflowId}" was modified concurrently: expected version ${expectedVersion}, current version ${actualVersion}`
    )
    this.name = 'WorkflowConflictError'
  }
}

export interface WorkflowStorage {
  /** Получить все определения workflow (списком без узлов и соединений) */
  list(): Promise<WorkflowListItem[]>

  /** Получить определение по ID или undefined, если не найдено */
  getById(id: string): Promise<WorkflowDefinition | undefined>

  /** Создать новое определение. Генерирует id, version=1, временные отметки. */
  create(request: CreateWorkflowRequest): Promise<WorkflowDefinition>

  /** Обновить существующее определение.
   * Увеличивает version на 1, обновляет updatedAt.
   * Не позволяет изменить id или createdAt.
   * Возвращает undefined, если определение не найдено.
   * Реализации с постоянным хранилищем могут бросать WorkflowConflictError,
   * если запись изменилась между чтением и записью (optimistic concurrency).
   */
  update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined>
}

/**
 * In-memory реализация WorkflowStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryWorkflowStorage implements WorkflowStorage {
  private workflows = new Map<string, WorkflowDefinition>()

  async list(): Promise<WorkflowListItem[]> {
    return Array.from(this.workflows.values()).map((w) => ({
      id: w.id,
      name: w.name,
      version: w.version,
      createdAt: w.createdAt,
      updatedAt: w.updatedAt,
    }))
  }

  async getById(id: string): Promise<WorkflowDefinition | undefined> {
    return this.workflows.get(id)
  }

  async create(request: CreateWorkflowRequest): Promise<WorkflowDefinition> {
    const now = new Date().toISOString()
    const id = `wf_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`

    const definition: WorkflowDefinition = {
      id,
      name: request.name,
      version: 1,
      nodes: request.nodes,
      connections: request.connections,
      createdAt: now,
      updatedAt: now,
    }

    this.workflows.set(id, definition)
    return definition
  }

  async update(
    id: string,
    request: UpdateWorkflowRequest
  ): Promise<WorkflowDefinition | undefined> {
    const existing = this.workflows.get(id)
    if (!existing) {
      return undefined
    }

    const now = new Date().toISOString()
    const updated: WorkflowDefinition = {
      id: existing.id, // не меняется
      name: request.name ?? existing.name,
      version: existing.version + 1, // увеличиваем версию
      nodes: request.nodes ?? existing.nodes,
      connections: request.connections ?? existing.connections,
      createdAt: existing.createdAt, // не меняется
      updatedAt: now,
    }

    this.workflows.set(id, updated)
    return updated
  }
}

/**
 * Интерфейс хранилища запусков workflow.
 * Данные теряются при перезапуске Worker — документированное ограничение.
 */
export interface RunStorage {
  /** Создать новый запуск workflow. Генерирует id, статус 'queued', временные отметки. */
  create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
  }): Promise<WorkflowRun>

  /** Получить запуск по ID или undefined, если не найден */
  getById(id: string): Promise<WorkflowRun | undefined>

  /** Получить все запуски конкретного workflow */
  listByWorkflow(workflowId: string): Promise<WorkflowRun[]>

  /** Обновить запуск (статус, шаги, результат, ошибка). */
  updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined>
}

/**
 * In-memory реализация RunStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()

  async create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
  }): Promise<WorkflowRun> {
    const now = new Date().toISOString()
    const id = `run_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`

    // Глубокая копия снимка определения, чтобы защитить от мутации
    // исходного объекта workflow после создания запуска.
    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.parse(JSON.stringify(runData.workflowDefinitionSnapshot))
      : undefined

    const run: WorkflowRun = {
      id,
      workflowId: runData.workflowId,
      workflowVersion: runData.workflowVersion,
      workflowDefinitionSnapshot: snapshot,
      status: 'queued',
      input: runData.input,
      steps: [],
      createdAt: now,
    }

    this.runs.set(id, run)
    return run
  }

  async getById(id: string): Promise<WorkflowRun | undefined> {
    return this.runs.get(id)
  }

  async listByWorkflow(workflowId: string): Promise<WorkflowRun[]> {
    return Array.from(this.runs.values()).filter(
      (r) => r.workflowId === workflowId
    )
  }

  async updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined> {
    const existing = this.runs.get(id)
    if (!existing) {
      return undefined
    }
    const updated: WorkflowRun = { ...existing, ...updates }
    this.runs.set(id, updated)
    return updated
  }
}